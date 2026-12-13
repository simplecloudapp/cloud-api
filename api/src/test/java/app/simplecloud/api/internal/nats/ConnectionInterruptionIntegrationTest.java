package app.simplecloud.api.internal.nats;

import io.nats.client.Connection;
import io.nats.client.ConnectionListener;
import io.nats.client.Dispatcher;
import io.nats.client.Subscription;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class ConnectionInterruptionIntegrationTest {

    // Run against an isolated broker with NATS_TEST_URL=nats://127.0.0.1:4222.
    @Test
    void disconnectReconnectAndResubscribeOfTheCurrentConnectionEachRunTheInterruptionListener() throws Exception {
        String url = System.getenv("NATS_TEST_URL");
        assumeTrue(url != null && !url.isBlank(), "set NATS_TEST_URL to run broker integration tests");
        NatsFailoverConnectionManager manager = new NatsFailoverConnectionManager(
                url, "network-1", "secret", Duration.ofSeconds(30)
        );
        AtomicInteger interruptionListenerRuns = new AtomicInteger();
        CountDownLatch threeInterruptionListenerRuns = new CountDownLatch(3);
        manager.addInterruptionListener(() -> {
            interruptionListenerRuns.incrementAndGet();
            threeInterruptionListenerRuns.countDown();
        });
        List<ConnectionListener.Events> connectionEvents = new CopyOnWriteArrayList<>();
        CountDownLatch resubscribed = new CountDownLatch(1);
        try {
            Connection connection = manager.getConnection();
            awaitConnected(connection);
            connection.addConnectionListener((eventConnection, event) -> {
                connectionEvents.add(event);
                if (event == ConnectionListener.Events.RESUBSCRIBED) {
                    resubscribed.countDown();
                }
            });

            connection.forceReconnect();

            assertTrue(resubscribed.await(10, TimeUnit.SECONDS), "connection was not resubscribed");
            assertTrue(threeInterruptionListenerRuns.await(10, TimeUnit.SECONDS), "interruption listener did not run three times");
            List<ConnectionListener.Events> interruptionEvents = List.of(
                    ConnectionListener.Events.DISCONNECTED,
                    ConnectionListener.Events.RECONNECTED,
                    ConnectionListener.Events.RESUBSCRIBED);
            assertEquals(interruptionEvents, connectionEvents);
            assertEquals(3, interruptionListenerRuns.get());
        } finally {
            manager.shutdown();
        }
    }

    @Test
    void aSubscriptionWithAMessageLimitStaysActiveUntilTheLimit() throws Exception {
        String url = System.getenv("NATS_TEST_URL");
        assumeTrue(url != null && !url.isBlank(), "set NATS_TEST_URL to run broker integration tests");
        NatsFailoverConnectionManager manager = new NatsFailoverConnectionManager(
                url, "network-1", "secret", Duration.ofSeconds(30)
        );
        try {
            Connection connection = manager.getConnection();
            awaitConnected(connection);
            Dispatcher dispatcher = connection.createDispatcher(null);
            CountDownLatch delivered = new CountDownLatch(1);
            Subscription subscription = dispatcher.subscribe("limited", message -> delivered.countDown());

            subscription.unsubscribe(1);
            assertTrue(subscription.isActive());
            connection.publish("limited", new byte[0]);
            assertTrue(delivered.await(5, TimeUnit.SECONDS));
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
