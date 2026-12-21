package app.simplecloud.api.internal.nats;

import app.simplecloud.api.CloudApiException;
import app.simplecloud.api.event.Subscription;
import io.nats.client.Connection;
import io.nats.client.MessageHandler;
import io.nats.client.Nats;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class NatsSessionTest {

    private final String subject = "test." + UUID.randomUUID();
    private final SharedNatsConnection shared = new SharedNatsConnection("nats://localhost");

    @Test
    void aClosedSessionCannotSendOrOpenNewSubscriptions() {
        NatsSession session = new NatsSession(shared);
        NatsDispatcher dispatcher = session.openDispatcher();
        Subscription subscription = dispatcher.subscribe(subject, message -> fail());
        CloudApiException failure = assertThrows(CloudApiException.class, () -> session.publish(subject, new byte[0]));
        assertEquals(CloudApiException.Reason.UNAVAILABLE, failure.getReason());

        session.close();
        session.close();
        subscription.unsubscribe();
        assertFalse(session.isConnected());
        assertThrows(IllegalStateException.class, session::openDispatcher);
        assertThrows(IllegalStateException.class, () -> dispatcher.subscribe(subject, message -> fail()));
        assertThrows(IllegalStateException.class, () -> session.publish(subject, new byte[0]));
        assertThrows(IllegalStateException.class, () -> session.request(subject, new byte[0], Duration.ofSeconds(1)));
    }

    @Test
    void identicalSubscriptionsCanBeCancelledIndependentlyBeforeAndAfterSwitchingBrokers() throws Exception {
        String url = brokerUrl();
        try (Connection first = Nats.connect(url);
             Connection replacement = Nats.connect(url);
             NatsSession session = new NatsSession(shared)) {
            NatsDispatcher dispatcher = session.openDispatcher();
            AtomicInteger deliveries = new AtomicInteger();
            MessageHandler handler = message -> deliveries.incrementAndGet();
            Subscription cancelledBeforeConnect = dispatcher.subscribe(subject, handler);
            Subscription cancelledAfterSwitch = dispatcher.subscribe(subject, handler);
            dispatcher.subscribe(subject, handler);

            cancelledBeforeConnect.unsubscribe();
            shared.bindAndSwitch(first);
            publishAndWaitForDelivery(session, dispatcher);
            assertEquals(2, deliveries.get());

            RetiredConnection previous = shared.bindAndSwitch(replacement).orElseThrow();
            previous.flushAndClose();
            cancelledAfterSwitch.unsubscribe();
            cancelledAfterSwitch.unsubscribe();
            publishAndWaitForDelivery(session, dispatcher);
            assertEquals(3, deliveries.get());
        }
    }

    @Test
    void aFailedReplacementLeavesEverySubscriptionOnTheOriginalBroker() throws Exception {
        String url = brokerUrl();
        try (Connection first = Nats.connect(url);
             Connection candidate = Nats.connect(url);
             NatsSession session = new NatsSession(shared)) {
            shared.bindAndSwitch(first);
            NatsDispatcher dispatcher = session.openDispatcher();
            AtomicInteger deliveries = new AtomicInteger();
            Subscription cancelled = dispatcher.subscribe(subject, message -> deliveries.incrementAndGet());
            dispatcher.subscribe(subject, message -> deliveries.incrementAndGet());
            session.openDispatcher().subscribe(subject + ".second", message -> fail());

            Connection failingCandidate = failOnSecondDispatcher(candidate);
            assertThrows(IllegalStateException.class, () -> shared.bindAndSwitch(failingCandidate));
            candidate.close();
            assertSame(first, shared.requireConnection());

            cancelled.unsubscribe();
            publishAndWaitForDelivery(session, dispatcher);
            assertEquals(1, deliveries.get());
        }
    }

    @Test
    void cancellationAlsoCoversMessagesQueuedBeforeTheOldConnectionCloses() throws Exception {
        String url = brokerUrl();
        try (Connection first = Nats.connect(url);
             Connection replacement = Nats.connect(url);
             NatsSession session = new NatsSession(shared)) {
            shared.bindAndSwitch(first);
            NatsDispatcher dispatcher = session.openDispatcher();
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

            RetiredConnection previous = shared.bindAndSwitch(replacement).orElseThrow();
            cancelled.unsubscribe();
            resume.countDown();

            assertTrue(delivered.await(2, TimeUnit.SECONDS), "An active listener lost its queued message");
            assertEquals(0, cancelledDeliveries.get());
            previous.flushAndClose();
        }
    }

    @Test
    void aPluginCanCancelAfterTheBrokerConnectionHasClosed() throws Exception {
        try (Connection first = Nats.connect(brokerUrl());
             NatsSession session = new NatsSession(shared)) {
            shared.bindAndSwitch(first);
            Subscription subscription = session.openDispatcher().subscribe(subject, message -> fail());
            first.close();
            subscription.unsubscribe();
        }
    }

    private void publishAndWaitForDelivery(NatsSession session, NatsDispatcher dispatcher) throws Exception {
        // A marker on the same dispatcher runs after every handler for the preceding message.
        CountDownLatch marker = new CountDownLatch(1);
        String markerSubject = subject + ".done";
        try (Subscription ignored = dispatcher.subscribe(markerSubject, message -> marker.countDown())) {
            session.publish(subject, new byte[0]);
            session.publish(markerSubject, new byte[0]);
            assertTrue(marker.await(5, TimeUnit.SECONDS));
        }
    }

    private static Connection failOnSecondDispatcher(Connection candidate) {
        AtomicInteger created = new AtomicInteger();
        return (Connection) Proxy.newProxyInstance(Connection.class.getClassLoader(), new Class<?>[]{Connection.class},
                (proxy, method, args) -> {
                    if (!method.getName().equals("createDispatcher")) {
                        throw new AssertionError(method.getName());
                    }
                    int number = created.incrementAndGet();
                    if (number == 2) {
                        throw new IllegalStateException("Second dispatcher rejected");
                    }
                    return candidate.createDispatcher();
                });
    }

    private static String brokerUrl() {
        String url = System.getenv("NATS_TEST_URL");
        assumeTrue(url != null && !url.isBlank(), "Set NATS_TEST_URL to run broker tests");
        return url;
    }
}
