package app.simplecloud.api.internal.nats;

import io.nats.client.Connection;
import io.nats.client.Dispatcher;
import io.nats.client.Subscription;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.lang.reflect.Proxy;
import java.time.Duration;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.assertFalse;

class SubscriptionProxyActivityTest {

    private final AtomicBoolean brokerSubscriptionActive = new AtomicBoolean(true);
    private NatsFailoverConnectionManager manager;

    @BeforeEach
    void connectToAFakeBroker() throws ReflectiveOperationException {
        // Nothing listens on port 1, so the manager's own connect attempts fail and leave the fake in place.
        manager = new NatsFailoverConnectionManager("nats://127.0.0.1:1", "network-1", "secret", Duration.ofSeconds(30));
        Field field = NatsFailoverConnectionManager.class.getDeclaredField("connectionRef");
        field.setAccessible(true);
        @SuppressWarnings("unchecked")
        AtomicReference<Connection> connectionRef = (AtomicReference<Connection>) field.get(manager);
        connectionRef.set(fakeBrokerConnection());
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
    private Connection fakeBrokerConnection() {
        Subscription subscription = proxy(Subscription.class, "isActive", brokerSubscriptionActive::get);
        Dispatcher dispatcher = proxy(Dispatcher.class, "subscribe", () -> subscription);
        return (Connection) Proxy.newProxyInstance(
                Connection.class.getClassLoader(),
                new Class<?>[]{Connection.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "createDispatcher" -> dispatcher;
                    case "getStatus" -> Connection.Status.CONNECTED;
                    case "closeDispatcher", "flush", "close" -> null;
                    default -> throw new AssertionError("Unexpected connection call: " + method.getName());
                }
        );
    }

    private static <T> T proxy(Class<T> type, String methodName, Supplier<Object> answer) {
        return type.cast(Proxy.newProxyInstance(
                type.getClassLoader(),
                new Class<?>[]{type},
                (proxy, method, args) -> {
                    if (method.getName().equals(methodName)) {
                        return answer.get();
                    }
                    throw new AssertionError("Unexpected " + type.getSimpleName() + " call: " + method.getName());
                }
        ));
    }
}
