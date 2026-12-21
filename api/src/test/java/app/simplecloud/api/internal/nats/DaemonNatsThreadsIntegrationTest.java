package app.simplecloud.api.internal.nats;

import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class DaemonNatsThreadsIntegrationTest {

    // Run against an isolated broker with NATS_TEST_URL=nats://127.0.0.1:4222.
    @Test
    void openConnectionCannotKeepTheJvmAlive() throws Exception {
        String url = System.getenv("NATS_TEST_URL");
        assumeTrue(url != null && !url.isBlank(), "set NATS_TEST_URL to run broker integration tests");
        Set<Thread> threadsBeforeConnecting = Thread.getAllStackTraces().keySet();

        NatsFailoverConnectionManager manager = NatsFailoverConnectionManager.createOnDaemonThreads(
                url, "network-1", "secret", Duration.ofSeconds(30)
        );
        try (NatsSession connection = manager.openSession()) {
            awaitConnected(connection);
            String subject = "network-1.test." + UUID.randomUUID();
            CountDownLatch received = new CountDownLatch(1);
            connection.openDispatcher().subscribe(subject, message -> received.countDown());
            connection.publish(subject, new byte[0]);
            assertTrue(received.await(5, TimeUnit.SECONDS), "loopback message timed out");

            assertEquals(List.of(), findNewNonDaemonThreadNames(threadsBeforeConnecting));
        } finally {
            manager.shutdown();
        }
    }

    private static List<String> findNewNonDaemonThreadNames(Set<Thread> threadsBeforeConnecting) {
        List<String> nonDaemonThreadNames = new ArrayList<>();
        for (Thread thread : Thread.getAllStackTraces().keySet()) {
            if (!thread.isDaemon() && !threadsBeforeConnecting.contains(thread)) {
                nonDaemonThreadNames.add(thread.getName());
            }
        }
        return nonDaemonThreadNames;
    }

    private static void awaitConnected(NatsClient connection) throws InterruptedException {
        long deadline = System.nanoTime() + Duration.ofSeconds(10).toNanos();
        while (!connection.isConnected() && System.nanoTime() < deadline) {
            Thread.sleep(10);
        }
        assertTrue(connection.isConnected(), "NATS connection timed out");
    }
}
