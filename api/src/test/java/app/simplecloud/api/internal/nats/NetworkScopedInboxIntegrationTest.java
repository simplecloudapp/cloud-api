package app.simplecloud.api.internal.nats;

import io.nats.client.Connection;
import io.nats.client.Message;
import io.nats.client.Nats;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class NetworkScopedInboxIntegrationTest {

    // Run against an isolated broker with NATS_TEST_URL=nats://127.0.0.1:4222.
    @Test
    void requestsUseNetworkInboxesAfterConnectingAndReconnecting() throws Exception {
        String url = System.getenv("NATS_TEST_URL");
        assumeTrue(url != null && !url.isBlank(), "set NATS_TEST_URL to run broker integration tests");

        String subject = "network-1.test." + UUID.randomUUID();
        try (Connection responder = Nats.connect(url)) {
            responder.createDispatcher(message -> responder.publish(
                    message.getReplyTo(), message.getReplyTo().getBytes(StandardCharsets.UTF_8)
            )).subscribe(subject);
            responder.flush(Duration.ofSeconds(5));

            NatsConnectionManager manager = new NatsConnectionManager(
                    url, "network-1", "secret", Duration.ofSeconds(30)
            );
            manager.start();
            try (SharedConnectionNatsClient connection = manager.openClient()) {
                awaitConnected(connection);
                assertScopedRequest(connection, subject);

                Connection first = physicalConnection(manager);
                first.forceReconnect();
                awaitConnected(connection);
                assertSame(first, physicalConnection(manager));
                assertScopedRequest(connection, subject);

                first.close();
                awaitConnected(connection);
                assertNotSame(first, physicalConnection(manager));
                assertScopedRequest(connection, subject);
            } finally {
                manager.close();
            }
        }
    }

    private static Connection physicalConnection(NatsConnectionManager manager) throws Exception {
        Field field = NatsConnectionManager.class.getDeclaredField("connectionHolder");
        field.setAccessible(true);
        NatsConnectionHolder connectionHolder = (NatsConnectionHolder) field.get(manager);
        return connectionHolder.requireConnection();
    }

    private static void assertScopedRequest(NatsClient connection, String subject) throws Exception {
        Message response = connection.request(subject, new byte[0], Duration.ofSeconds(5));
        assertNotNull(response, "request timed out");
        assertTrue(new String(response.getData(), StandardCharsets.UTF_8).startsWith("network-1._INBOX."));
    }

    private static void awaitConnected(NatsClient connection) throws InterruptedException {
        long deadline = System.nanoTime() + Duration.ofSeconds(10).toNanos();
        while (!connection.isConnected() && System.nanoTime() < deadline) {
            Thread.sleep(10);
        }
        assertTrue(connection.isConnected(), "NATS connection timed out");
    }
}
