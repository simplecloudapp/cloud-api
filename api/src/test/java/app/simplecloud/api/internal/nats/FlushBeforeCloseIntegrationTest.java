package app.simplecloud.api.internal.nats;

import app.simplecloud.api.CloudApiOptions;
import app.simplecloud.api.internal.PlatformClient;
import io.nats.client.Connection;
import io.nats.client.Nats;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class FlushBeforeCloseIntegrationTest {

    private static final int MESSAGE_COUNT = 2_000;
    private static final int MESSAGE_SIZE = 16 * 1024;
    // Long enough that close() is already waiting for the executor, short enough to fit its one-second budget.
    private static final Duration PUBLISH_DELAY = Duration.ofMillis(200);

    // Run against an isolated broker with NATS_TEST_URL=nats://127.0.0.1:4222.
    @Test
    void closeDeliversMessagesStillInTheOutgoingQueue() throws Exception {
        String url = natsTestUrl();
        String subject = "network-1.test." + UUID.randomUUID();
        AtomicInteger received = new AtomicInteger();
        try (Connection subscriber = Nats.connect(url)) {
            subscriber.createDispatcher(message -> received.incrementAndGet()).subscribe(subject);
            subscriber.flush(Duration.ofSeconds(5));

            NatsConnectionManager manager = new NatsConnectionManager(
                    url, "network-1", "secret", Duration.ofSeconds(30)
            );
            manager.start();
            try (SharedConnectionNatsClient client = manager.openClient()) {
                awaitConnected(client);
                byte[] payload = new byte[MESSAGE_SIZE];
                for (int i = 0; i < MESSAGE_COUNT; i++) {
                    client.publish(subject, payload);
                }
            } finally {
                manager.close();
            }

            awaitCount(received, MESSAGE_COUNT);
            assertEquals(MESSAGE_COUNT, received.get());
        }
    }

    @Test
    void closeDeliversAMessageFromATaskStillRunningOnTheExecutor() throws Exception {
        String url = natsTestUrl();
        String subject = "network-1.test." + UUID.randomUUID();
        CountDownLatch received = new CountDownLatch(1);
        try (Connection subscriber = Nats.connect(url)) {
            subscriber.createDispatcher(message -> received.countDown()).subscribe(subject);
            subscriber.flush(Duration.ofSeconds(5));

            CloudApiOptions options = CloudApiOptions.builder()
                    .natsUrl(url)
                    .networkId("network-1")
                    .networkSecret("secret")
                    .disableCache()
                    .build();
            try (PlatformClient client = PlatformClient.open(options)) {
                NatsClient natsClient = client.getNatsClient();
                awaitConnected(natsClient);
                CountDownLatch taskStarted = new CountDownLatch(1);
                client.getExecutor().execute(() -> {
                    taskStarted.countDown();
                    try {
                        Thread.sleep(PUBLISH_DELAY);
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    }
                    natsClient.publish(subject, new byte[]{1});
                });
                assertTrue(taskStarted.await(5, TimeUnit.SECONDS));
            }

            assertTrue(received.await(5, TimeUnit.SECONDS), "message from the running task was lost");
        }
    }

    private static String natsTestUrl() {
        String url = System.getenv("NATS_TEST_URL");
        assumeTrue(url != null && !url.isBlank(), "set NATS_TEST_URL to run broker integration tests");
        return url;
    }

    private static void awaitCount(AtomicInteger counter, int expected) throws InterruptedException {
        long deadline = System.nanoTime() + Duration.ofSeconds(10).toNanos();
        while (counter.get() < expected && System.nanoTime() < deadline) {
            Thread.sleep(10);
        }
    }

    private static void awaitConnected(NatsClient natsClient) throws InterruptedException {
        long deadline = System.nanoTime() + Duration.ofSeconds(10).toNanos();
        while (!natsClient.isConnected() && System.nanoTime() < deadline) {
            Thread.sleep(10);
        }
        assertTrue(natsClient.isConnected(), "NATS connection timed out");
    }
}
