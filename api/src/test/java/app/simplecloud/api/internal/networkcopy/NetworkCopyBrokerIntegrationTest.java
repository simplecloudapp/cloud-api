package app.simplecloud.api.internal.networkcopy;

import app.simplecloud.api.CloudApi;
import app.simplecloud.api.CloudApiOptions;
import app.simplecloud.api.server.Server;
import io.nats.client.Connection;
import io.nats.client.Nats;
import okhttp3.mockwebserver.Dispatcher;
import okhttp3.mockwebserver.MockResponse;
import okhttp3.mockwebserver.MockWebServer;
import okhttp3.mockwebserver.RecordedRequest;
import okio.Buffer;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import static app.simplecloud.api.internal.networkcopy.TestStates.HISTORY;
import static app.simplecloud.api.internal.networkcopy.TestStates.batch;
import static app.simplecloud.api.internal.networkcopy.TestStates.id;
import static app.simplecloud.api.internal.networkcopy.TestStates.json;
import static app.simplecloud.api.internal.networkcopy.TestStates.server;
import static app.simplecloud.api.internal.networkcopy.TestStates.snapshot;
import static build.buf.gen.simplecloud.controller.v2.StateCopyMode.STATE_COPY_MODE_ANSWER;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * Runs a plugin's {@link CloudApi} against a real broker, with a local HTTP server in the Controller's place. Runs
 * only with NATS_TEST_URL set to an isolated broker, such as nats://127.0.0.1:4222.
 */
class NetworkCopyBrokerIntegrationTest {

    private static final String SERVER_ID = id(1);

    private final String networkId = "network-" + UUID.randomUUID();
    private final List<String> requests = new CopyOnWriteArrayList<>();

    @Test
    void aPluginReadsFromTheCopyAndSeesItsOwnWriteThere() throws Exception {
        String natsUrl = System.getenv("NATS_TEST_URL");
        assumeTrue(natsUrl != null && !natsUrl.isBlank(), "set NATS_TEST_URL to run broker integration tests");

        try (MockWebServer controller = startController();
             Connection publisher = Nats.connect(natsUrl);
             CloudApi api = CloudApi.create(CloudApiOptions.builder()
                     .natsUrl(natsUrl)
                     .controllerUrl("http://" + controller.getHostName() + ":" + controller.getPort())
                     .networkId(networkId)
                     .networkSecret("secret")
                     .build())) {

            Server server = api.server().getServerById(SERVER_ID).get(5, TimeUnit.SECONDS);
            assertEquals(SERVER_ID, server.getServerId());

            CompletableFuture<Map<String, Object>> write =
                    api.server().updateServerProperties(SERVER_ID, Map.of("motd", "hello"));
            assertThrows(TimeoutException.class, () -> write.get(300, TimeUnit.MILLISECONDS));
            publisher.publish(networkId + ".state.v1.batch", batch(1, 2)
                    .addServers(server(SERVER_ID).setPropertiesJson(json("{\"motd\":\"hello\"}")))
                    .build().toByteArray());
            write.get(5, TimeUnit.SECONDS);

            Server written = api.server().getServerById(SERVER_ID).get(5, TimeUnit.SECONDS);
            assertEquals("hello", written.getProperties().get("motd"));
            assertEquals(List.of("GET /v0/network-state", "PATCH /v0/servers/properties"), requests);
        }
    }

    private MockWebServer startController() throws Exception {
        MockWebServer controller = new MockWebServer();
        controller.setDispatcher(new Dispatcher() {
            @Override
            public MockResponse dispatch(RecordedRequest request) {
                String path = request.getRequestUrl().encodedPath();
                requests.add(request.getMethod() + " " + path);
                return switch (path) {
                    case "/v0/network-state" -> snapshotAnswer();
                    case "/v0/servers/properties" -> new MockResponse()
                            .setHeader("Content-Type", "application/json")
                            .setHeader("X-SC-State-History", Long.toUnsignedString(HISTORY))
                            .setHeader("X-SC-State-Revision", "2")
                            .setBody("{\"properties\":{\"motd\":\"hello\"}}");
                    default -> new MockResponse().setResponseCode(500);
                };
            }
        });
        controller.start();
        return controller;
    }

    private static MockResponse snapshotAnswer() {
        byte[] snapshot = snapshot(STATE_COPY_MODE_ANSWER, 1).addServers(server(SERVER_ID)).build().toByteArray();
        return new MockResponse()
                .setHeader("Content-Type", "application/x-protobuf")
                .setBody(new Buffer().write(snapshot));
    }
}
