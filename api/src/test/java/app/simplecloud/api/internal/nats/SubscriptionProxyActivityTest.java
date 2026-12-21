package app.simplecloud.api.internal.nats;

import io.nats.client.Connection;
import io.nats.client.Dispatcher;
import io.nats.client.Subscription;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.time.Duration;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.assertFalse;

class SubscriptionProxyActivityTest {

    private final AtomicBoolean brokerSubscriptionActive = new AtomicBoolean(true);
    private NatsFailoverConnectionManager manager;

    @BeforeEach
    void connectToAFakeBroker() {
        // Nothing listens on port 1, so the manager's own connect attempts fail and leave the fake in place.
        manager = new NatsFailoverConnectionManager("nats://127.0.0.1:1", "network-1", "secret", Duration.ofSeconds(30));
        ActiveNatsConnection activeConnection = (ActiveNatsConnection) manager.getBrokerConnection();
        activeConnection.setCurrent(fakeBroker(Connection.class));
    }

    @AfterEach
    void shutDown() {
        manager.shutdown();
    }

    @Test
    void closingTheDispatcherEndsItsSubscriptionWhileTheBrokerStillClosesIt() {
        Connection connection = manager.getConnection();
        Dispatcher dispatcher = connection.createDispatcher(null);
        Subscription subscription = dispatcher.subscribe("subject", message -> {
        });

        connection.closeDispatcher(dispatcher);

        assertFalse(subscription.isActive());
    }

    @Test
    void aSubscriptionTheBrokerEndedIsInactive() {
        Dispatcher dispatcher = manager.getConnection().createDispatcher(null);
        Subscription subscription = dispatcher.subscribe("subject", message -> {
        });

        brokerSubscriptionActive.set(false);

        assertFalse(subscription.isActive());
    }

    // closeDispatcher returns before the subscription ends, as jnats may.
    private <T> T fakeBroker(Class<T> type) {
        return type.cast(Proxy.newProxyInstance(
                type.getClassLoader(),
                new Class<?>[]{type},
                (proxy, method, args) -> switch (method.getName()) {
                    case "createDispatcher" -> fakeBroker(Dispatcher.class);
                    case "subscribe" -> fakeBroker(Subscription.class);
                    case "isActive" -> brokerSubscriptionActive.get();
                    case "getStatus" -> Connection.Status.CONNECTED;
                    case "closeDispatcher", "flush", "close" -> null;
                    default -> throw new AssertionError("Unexpected " + type.getSimpleName() + " call: " + method.getName());
                }
        ));
    }
}
