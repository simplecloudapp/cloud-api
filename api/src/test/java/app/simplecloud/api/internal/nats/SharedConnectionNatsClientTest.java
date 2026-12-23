package app.simplecloud.api.internal.nats;

import app.simplecloud.api.CloudApiException;
import app.simplecloud.api.event.Subscription;
import io.nats.client.Connection;
import io.nats.client.MessageHandler;
import io.nats.client.Nats;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class SharedConnectionNatsClientTest {

    private final String subject = "test." + UUID.randomUUID();
    private final NatsConnectionHolder connectionHolder = new NatsConnectionHolder("nats://localhost");

    @Test
    void aClosedClientCannotSendOrOpenNewSubscriptions() {
        SharedConnectionNatsClient client = new SharedConnectionNatsClient(connectionHolder);
        NatsDispatcher dispatcher = client.openDispatcher();
        Subscription subscription = dispatcher.subscribe(subject, message -> fail());
        assertUnavailable(() -> client.publish(subject, new byte[0]));

        client.close();
        client.close();
        subscription.unsubscribe();
        assertFalse(client.isConnected());
        assertThrows(IllegalStateException.class, client::openDispatcher);
        assertThrows(IllegalStateException.class, () -> dispatcher.subscribe(subject, message -> fail()));
        assertThrows(IllegalStateException.class, () -> client.publish(subject, new byte[0]));
        assertThrows(IllegalStateException.class, () -> client.request(subject, new byte[0], Duration.ofSeconds(1)));
    }

    @Test
    void identicalSubscriptionsCanBeCancelledIndependentlyBeforeAndAfterReplacingTheConnection() throws Exception {
        String url = brokerUrl();
        try (Connection first = Nats.connect(url);
             Connection replacement = Nats.connect(url);
             SharedConnectionNatsClient client = new SharedConnectionNatsClient(connectionHolder)) {
            NatsDispatcher dispatcher = client.openDispatcher();
            AtomicInteger deliveries = new AtomicInteger();
            MessageHandler handler = message -> deliveries.incrementAndGet();
            Subscription cancelledBeforeConnect = dispatcher.subscribe(subject, handler);
            Subscription cancelledAfterSwitch = dispatcher.subscribe(subject, handler);
            dispatcher.subscribe(subject, handler);

            cancelledBeforeConnect.unsubscribe();
            connectionHolder.attach(first);
            publishAndWaitForDelivery(client, dispatcher);
            assertEquals(2, deliveries.get());

            connectionHolder.detach();
            first.close();
            connectionHolder.attach(replacement);
            cancelledAfterSwitch.unsubscribe();
            cancelledAfterSwitch.unsubscribe();
            publishAndWaitForDelivery(client, dispatcher);
            assertEquals(3, deliveries.get());
        }
    }

    @Test
    void withoutAConnectionSendingFailsAndSubscribingWaitsForTheNextConnection() throws Exception {
        String url = brokerUrl();
        try (Connection first = Nats.connect(url);
             Connection replacement = Nats.connect(url);
             SharedConnectionNatsClient client = new SharedConnectionNatsClient(connectionHolder)) {
            connectionHolder.attach(first);
            connectionHolder.detach();
            assertFalse(client.isConnected());
            assertUnavailable(() -> client.publish(subject, new byte[0]));
            assertUnavailable(() -> client.request(subject, new byte[0], Duration.ofSeconds(1)));

            NatsDispatcher dispatcher = client.openDispatcher();
            AtomicInteger deliveries = new AtomicInteger();
            dispatcher.subscribe(subject, message -> deliveries.incrementAndGet());
            connectionHolder.attach(replacement);
            publishAndWaitForDelivery(client, dispatcher);
            assertEquals(1, deliveries.get());
        }
    }

    @Test
    void aSubscriptionOnAClosedConnectionStartsOnTheNextOne() throws Exception {
        String url = brokerUrl();
        try (Connection first = Nats.connect(url);
             Connection replacement = Nats.connect(url);
             SharedConnectionNatsClient client = new SharedConnectionNatsClient(connectionHolder)) {
            connectionHolder.attach(first);
            first.close();
            NatsDispatcher dispatcher = client.openDispatcher();
            AtomicInteger deliveries = new AtomicInteger();
            dispatcher.subscribe(subject, message -> deliveries.incrementAndGet());

            connectionHolder.detach();
            connectionHolder.attach(replacement);
            publishAndWaitForDelivery(client, dispatcher);
            assertEquals(1, deliveries.get());
        }
    }

    @Test
    void cancellationAlsoCoversMessagesThatAreAlreadyQueued() throws Exception {
        String url = brokerUrl();
        try (Connection first = Nats.connect(url);
             SharedConnectionNatsClient client = new SharedConnectionNatsClient(connectionHolder)) {
            connectionHolder.attach(first);
            NatsDispatcher dispatcher = client.openDispatcher();
            CountDownLatch blocked = new CountDownLatch(1);
            CountDownLatch resume = new CountDownLatch(1);
            CountDownLatch delivered = new CountDownLatch(1);
            AtomicInteger cancelledDeliveries = new AtomicInteger();

            dispatcher.subscribe(subject + ".pause", message -> {
                blocked.countDown();
                resume.await(5, TimeUnit.SECONDS);
            });
            Subscription cancelled = dispatcher.subscribe(subject, message -> cancelledDeliveries.incrementAndGet());
            dispatcher.subscribe(subject + ".last", message -> delivered.countDown());

            first.publish(subject + ".pause", new byte[0]);
            first.publish(subject, new byte[0]);
            first.publish(subject + ".last", new byte[0]);
            first.flush(Duration.ofSeconds(5));
            assertTrue(blocked.await(5, TimeUnit.SECONDS));
            assertEquals(3, first.getStatistics().getInMsgs());

            cancelled.unsubscribe();
            resume.countDown();

            assertTrue(delivered.await(2, TimeUnit.SECONDS), "An active listener lost its queued message");
            assertEquals(0, cancelledDeliveries.get());
        }
    }

    @Test
    void aPluginCanCancelAfterTheBrokerConnectionHasClosed() throws Exception {
        try (Connection first = Nats.connect(brokerUrl());
             SharedConnectionNatsClient client = new SharedConnectionNatsClient(connectionHolder)) {
            connectionHolder.attach(first);
            Subscription subscription = client.openDispatcher().subscribe(subject, message -> fail());
            first.close();
            subscription.unsubscribe();
        }
    }

    private void publishAndWaitForDelivery(SharedConnectionNatsClient client, NatsDispatcher dispatcher) throws Exception {
        // A marker on the same dispatcher runs after every handler for the preceding message.
        CountDownLatch marker = new CountDownLatch(1);
        String markerSubject = subject + ".done";
        try (Subscription ignored = dispatcher.subscribe(markerSubject, message -> marker.countDown())) {
            client.publish(subject, new byte[0]);
            client.publish(markerSubject, new byte[0]);
            assertTrue(marker.await(5, TimeUnit.SECONDS));
        }
    }

    private static void assertUnavailable(Executable call) {
        CloudApiException failure = assertThrows(CloudApiException.class, call);
        assertEquals(CloudApiException.Reason.UNAVAILABLE, failure.getReason());
    }

    private static String brokerUrl() {
        String url = System.getenv("NATS_TEST_URL");
        assumeTrue(url != null && !url.isBlank(), "Set NATS_TEST_URL to run broker tests");
        return url;
    }
}
