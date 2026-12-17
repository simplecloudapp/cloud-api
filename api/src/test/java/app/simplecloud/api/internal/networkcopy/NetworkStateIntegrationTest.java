package app.simplecloud.api.internal.networkcopy;

import app.simplecloud.api.CloudApi;
import app.simplecloud.api.CloudApiOptions;
import app.simplecloud.api.internal.CloudApiImpl;
import build.buf.gen.simplecloud.controller.v2.NetworkState;
import build.buf.gen.simplecloud.controller.v2.ServerGroupUpdatedEvent;
import build.buf.gen.simplecloud.controller.v2.StateBatch;
import build.buf.gen.simplecloud.controller.v2.StateCopyMode;
import build.buf.gen.simplecloud.controller.v2.StateServerGroup;
import io.nats.client.Connection;
import io.nats.client.Nats;
import io.nats.client.impl.Headers;
import io.nats.client.impl.NatsMessage;
import okhttp3.mockwebserver.Dispatcher;
import okhttp3.mockwebserver.MockResponse;
import okhttp3.mockwebserver.MockWebServer;
import okhttp3.mockwebserver.RecordedRequest;
import okio.Buffer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import static app.simplecloud.api.internal.networkcopy.StateMessages.buildPulseAtRevision5;
import static app.simplecloud.api.internal.networkcopy.StateMessages.buildStateServerGroup;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class NetworkStateIntegrationTest {
    private static final String GROUP_ID = "0a000000-0000-4000-8000-000000000301";
    private static final String SERVER_ID = "0b000000-0000-4000-8000-000000000201";
    private final String networkId = UUID.randomUUID().toString();
    private final StateServerGroup lobby = buildStateServerGroup(GROUP_ID, "lobby", "2026-11-17T09:00:00Z");
    private final CountDownLatch stopReceived = new CountDownLatch(1);

    @Test
    @Timeout(25)
    void writesAndEventsWaitForTheirBatchesWhileOtherReadsStayLocal() throws Exception {
        String url = System.getenv("NATS_TEST_URL");
        assumeTrue(url != null && !url.isBlank(), "set NATS_TEST_URL to run broker integration tests");
        try (MockWebServer controller = new MockWebServer(); Connection publisher = Nats.connect(url)) {
            startController(controller);
            CloudApiOptions options = CloudApiOptions.builder()
                    .networkId(networkId).networkSecret("secret").disableCache()
                    .natsUrl(url).controllerUrl(controller.url("/").toString().replaceFirst("/$", "")).build();
            try (CloudApiImpl api = (CloudApiImpl) CloudApi.create(options)) {
                CompletableFuture<String> nameAtEvent = new CompletableFuture<>();
                api.event().group().onUpdated(event -> nameAtEvent.complete(groupName(api)));
                startCopy(api, publisher);
                int initialRequests = controller.getRequestCount();

                CompletableFuture<Void> stop = api.server().stopServer(SERVER_ID);
                assertTrue(stopReceived.await(5, TimeUnit.SECONDS));
                assertThrows(TimeoutException.class, () -> stop.get(150, TimeUnit.MILLISECONDS));
                publishGroupUpdateEvent(publisher, 6);
                assertThrows(TimeoutException.class, () -> nameAtEvent.get(150, TimeUnit.MILLISECONDS));
                for (int i = 0; i < 50; i++) {
                    assertEquals("lobby", groupName(api));
                }

                StateBatch batch = StateBatch.newBuilder().setHistoryId(1).setBaseRevision(5).setRevision(6)
                        .addServerGroups(lobby.toBuilder().setName("spawn")).build();
                publisher.publish(networkId + ".state.v1.batch", batch.toByteArray());
                stop.get(5, TimeUnit.SECONDS);
                assertEquals("spawn", groupName(api));
                assertEquals("spawn", nameAtEvent.get(5, TimeUnit.SECONDS));
                assertEquals(initialRequests + 1, controller.getRequestCount(), "Only the stop should use HTTP");
            }
        }
    }

    private void startCopy(CloudApiImpl api, Connection publisher) throws Exception {
        Connection connection = api.getNatsConnection();
        while (connection.getStatus() != Connection.Status.CONNECTED) {
            Thread.sleep(10);
        }
        connection.flush(Duration.ofSeconds(3));
        publisher.publish(networkId + ".state.v1.pulse", buildPulseAtRevision5().toByteArray());
        while (api.group().getAllGroups().join().isEmpty()) {
            Thread.sleep(10);
        }
    }

    private static String groupName(CloudApi api) {
        return api.group().getGroupById(GROUP_ID).join().getName();
    }

    private void publishGroupUpdateEvent(Connection publisher, long revision) {
        Headers headers = new Headers().put("X-SC-State-History", "1").put("X-SC-State-Revision", Long.toString(revision));
        ServerGroupUpdatedEvent event = ServerGroupUpdatedEvent.newBuilder()
                .setNetworkId(networkId).setServerGroupId(GROUP_ID).build();
        publisher.publish(NatsMessage.builder().subject(networkId + ".event.group.updated")
                .headers(headers).data(event.toByteArray()).build());
    }

    private void startController(MockWebServer controller) throws Exception {
        NetworkState snapshot = NetworkState.newBuilder()
                .setCopyMode(StateCopyMode.STATE_COPY_MODE_ANSWER)
                .setHistoryId(1).setRevision(5).addServerGroups(lobby).build();
        controller.setDispatcher(new Dispatcher() {
            @Override
            public MockResponse dispatch(RecordedRequest request) {
                if ("/v0/network-state".equals(request.getPath())) {
                    return new MockResponse().setBody(new Buffer().write(snapshot.toByteArray()));
                }
                if ("DELETE".equals(request.getMethod())) {
                    stopReceived.countDown();
                    return new MockResponse().setHeader("X-SC-State-History", "1")
                            .setHeader("X-SC-State-Revision", "6").setBody("{}");
                }
                return new MockResponse().setHeader("Content-Type", "application/json").setBody("{\"server_groups\":[]}");
            }
        });
        controller.start();
    }
}
