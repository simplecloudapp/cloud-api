package app.simplecloud.api.internal.state;

import app.simplecloud.api.CloudApiOptions;
import app.simplecloud.api.internal.CloudApiImpl;
import build.buf.gen.simplecloud.controller.v2.*;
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

import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class NetworkStateIntegrationTest {
    private final String network = UUID.randomUUID().toString();
    private final NetworkState snapshot = StateFixture.snapshot();

    @Test
    void pluginReadsFollowPulsesBatchesWritesAndEventHeaders() throws Exception {
        String url = System.getenv("NATS_TEST_URL");
        assumeTrue(url != null && !url.isBlank(), "set NATS_TEST_URL to run broker integration tests");
        try (MockWebServer controller = new MockWebServer(); Connection owner = Nats.connect(url)) {
            controller.setDispatcher(new Dispatcher() {
                @Override
                public MockResponse dispatch(RecordedRequest request) {
                    if (request.getPath().equals("/v0/network-state")) {
                        return new MockResponse().setHeader("Content-Type", "application/x-protobuf")
                                .setBody(new Buffer().write(snapshot.toByteArray()));
                    }
                    if (request.getMethod().equals("DELETE")) {
                        return new MockResponse().setHeader("X-SC-State-History", "3")
                                .setHeader("X-SC-State-Revision", "6").setBody("{}");
                    }
                    return new MockResponse().setHeader("Content-Type", "application/json")
                            .setBody("{\"server_groups\":[{\"name\":\"http\"}]}");
                }
            });
            controller.start();
            var options = CloudApiOptions.builder().networkId(network).networkSecret("secret").component("test")
                    .natsUrl(url).controllerUrl(controller.url("/").toString()).build();
            try (CloudApiImpl api = new CloudApiImpl(options)) {
                Connection connection = api.getNatsConnection();
                await(() -> connection.getStatus() == Connection.Status.CONNECTED);
                connection.flush(Duration.ofSeconds(3));
                assertEquals("http", groupName(api));
                assertNotNull(controller.takeRequest(5, TimeUnit.SECONDS));
                var pulse = StatePulse.newBuilder().setHistoryId(3).setRevision(5).setChecksum(11 ^ 12 ^ 13 ^ 14)
                        .setCopyMode(StateCopyMode.STATE_COPY_MODE_SYNC).addAllMetrics(snapshot.getMetricsList());
                owner.publish(network + ".state.v1.pulse", pulse.build().toByteArray());
                RecordedRequest load = controller.takeRequest(5, TimeUnit.SECONDS);
                assertNotNull(load);
                assertEquals("/v0/network-state", load.getPath());
                assertEquals("secret", load.getHeader("X-Network-Credential"));
                assertEquals(network, load.getHeader("X-Network-ID"));
                assertEquals("test", load.getHeader("X-SC-Component"));
                assertEquals("start", load.getHeader("X-SC-State-Load-Reason"));
                assertEquals("http", groupName(api));

                pulse.setCopyMode(StateCopyMode.STATE_COPY_MODE_ANSWER);
                owner.publish(network + ".state.v1.pulse", pulse.build().toByteArray());
                await(() -> groupName(api).equals("hub"));
                int requests = controller.getRequestCount();
                var server = api.server().getServerByNumericalId("hub", 2).join();
                assertEquals("hub", server.getGroup().getName());
                assertEquals(9, api.persistentServer().getPersistentServerByName("world").join().getPlayerCount());
                assertEquals(2, api.server().getAllServers().join().size());
                assertEquals(requests, controller.getRequestCount());

                api.server().stopServer(server.getServerId()).join();
                assertEquals("http", groupName(api));
                var batch = StateBatch.newBuilder().setHistoryId(3).setBaseRevision(5).setRevision(6)
                        .addServerGroups(snapshot.getServerGroups(0).toBuilder().setName("spawn"));
                owner.publish(network + ".state.v1.batch", batch.build().toByteArray());
                await(() -> groupName(api).equals("spawn"));

                CompletableFuture<String> observed = new CompletableFuture<>();
                api.event().group().onDeleted(event -> observed.complete(groupName(api)));
                connection.flush(Duration.ofSeconds(3));
                Headers headers = new Headers();
                headers.put("X-SC-State-History", "3");
                headers.put("X-SC-State-Revision", "7");
                owner.publish(NatsMessage.builder().subject(network + ".event.group.deleted").headers(headers)
                        .data(ServerGroupDeletedEvent.getDefaultInstance().toByteArray()).build());
                assertEquals("http", observed.get(5, TimeUnit.SECONDS));

                owner.publish(network + ".state.v1.batch", batch.setBaseRevision(6).setRevision(7).build().toByteArray());
                await(() -> groupName(api).equals("spawn"));
                owner.publish(network + ".state.v1.pulse", pulse.setCopyMode(StateCopyMode.STATE_COPY_MODE_OFF)
                        .setRevision(7).clearChecksum().build().toByteArray());
                await(() -> groupName(api).equals("http"));
            }
        }
    }

    private static String groupName(CloudApiImpl api) {
        return api.group().getAllGroups().join().getFirst().getName();
    }

    private static void await(BooleanSupplier condition) throws InterruptedException {
        long deadline = System.nanoTime() + Duration.ofSeconds(5).toNanos();
        while (!condition.getAsBoolean()) {
            if (System.nanoTime() >= deadline) fail("Timed out waiting for network state");
            Thread.sleep(10);
        }
    }
}
