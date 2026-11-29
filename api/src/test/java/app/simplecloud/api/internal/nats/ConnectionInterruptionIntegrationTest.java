package app.simplecloud.api.internal.nats;

import io.nats.client.Connection;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class ConnectionInterruptionIntegrationTest {

    // Run against an isolated broker with NATS_TEST_URL=nats://127.0.0.1:4222.
    @Test
    void disconnectAndReconnectOfTheCurrentConnectionEachRunTheInterruptionListener() throws Exception {
        String url = System.getenv("NATS_TEST_URL");
        assumeTrue(url != null && !url.isBlank(), "set NATS_TEST_URL to run broker integration tests");
        NatsFailoverConnectionManager manager = new NatsFailoverConnectionManager(
                url, "network-1", "secret", Duration.ofSeconds(30)
        );
        CountDownLatch disconnectAndReconnect = new CountDownLatch(2);
        manager.onConnectionInterrupted(disconnectAndReconnect::countDown);
        try {
            Connection connection = manager.getConnection();
            awaitConnected(connection);

            connection.forceReconnect();

            assertTrue(disconnectAndReconnect.await(10, TimeUnit.SECONDS), "interruption listener did not run twice");
        } finally {
            manager.shutdown();
        }
    }

    private static void awaitConnected(Connection connection) throws InterruptedException {
        long deadline = System.nanoTime() + Duration.ofSeconds(10).toNanos();
        while (connection.getStatus() != Connection.Status.CONNECTED && System.nanoTime() < deadline) {
            Thread.sleep(10);
        }
        assertEquals(Connection.Status.CONNECTED, connection.getStatus());
    }
}
