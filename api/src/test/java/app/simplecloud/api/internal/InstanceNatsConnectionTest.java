package app.simplecloud.api.internal;

import io.nats.client.Connection;
import io.nats.client.ConnectionListener;
import io.nats.client.Dispatcher;
import io.nats.client.Subscription;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.time.Duration;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class InstanceNatsConnectionTest {

    private final SharedConnection shared = new SharedConnection();

    @Test
    void closeEndsOnlyThisInstancesDispatchersAndSubscriptions() {
        InstanceNatsConnection closing = new InstanceNatsConnection(shared.connection);
        InstanceNatsConnection remaining = new InstanceNatsConnection(shared.connection);
        Dispatcher closingDispatcher = closing.asConnection().createDispatcher(null);
        Subscription closingSubscription = closing.asConnection().subscribe("network-1.closing");
        remaining.asConnection().createDispatcher(null);
        Subscription remainingSubscription = remaining.asConnection().subscribe("network-1.remaining");

        closing.close();

        assertClosedOnce(closingDispatcher);
        assertFalse(closingSubscription.isActive());
        assertTrue(remainingSubscription.isActive());
        assertFalse(shared.closed.get());
        assertEquals(Connection.Status.CONNECTED, remaining.asConnection().getStatus());
    }

    @Test
    void closedConnectionReportsClosedAndRejectsPublishes() {
        InstanceNatsConnection closed = new InstanceNatsConnection(shared.connection);

        closed.close();

        byte[] payload = new byte[0];
        assertEquals(Connection.Status.CLOSED, closed.asConnection().getStatus());
        assertThrows(IllegalStateException.class, () -> closed.asConnection().publish("network-1.closed", payload));
        assertTrue(shared.published.isEmpty());
    }

    @Test
    void closingTheConnectionLeavesTheSharedConnectionOpen() throws InterruptedException {
        InstanceNatsConnection instance = new InstanceNatsConnection(shared.connection);
        Dispatcher dispatcher = instance.asConnection().createDispatcher(null);

        instance.asConnection().close();

        assertClosedOnce(dispatcher);
        assertFalse(shared.closed.get());
        assertEquals(Connection.Status.CLOSED, instance.asConnection().getStatus());
    }

    @Test
    void drainingTheConnectionLeavesTheSharedConnectionOpen() throws Exception {
        InstanceNatsConnection instance = new InstanceNatsConnection(shared.connection);
        Subscription subscription = instance.asConnection().subscribe("network-1.draining");

        instance.asConnection().drain(Duration.ofSeconds(1)).get();

        assertFalse(subscription.isActive());
        assertFalse(shared.closed.get());
        assertEquals(Connection.Status.CLOSED, instance.asConnection().getStatus());
    }

    @Test
    void closeSkipsWhatTheCallerClosedAlready() {
        InstanceNatsConnection instance = new InstanceNatsConnection(shared.connection);
        Dispatcher dispatcher = instance.asConnection().createDispatcher(null);
        Subscription subscription = instance.asConnection().subscribe("network-1.unsubscribed");
        instance.asConnection().closeDispatcher(dispatcher);
        subscription.unsubscribe();

        assertDoesNotThrow(instance::close);

        assertClosedOnce(dispatcher);
        assertEquals(1, shared.unsubscribeCalls.get());
    }

    @Test
    void closeDispatcherRejectsADispatcherOfAnotherInstance() {
        InstanceNatsConnection instance = new InstanceNatsConnection(shared.connection);
        InstanceNatsConnection other = new InstanceNatsConnection(shared.connection);
        Dispatcher otherDispatcher = other.asConnection().createDispatcher(null);

        assertThrows(IllegalArgumentException.class, () -> instance.asConnection().closeDispatcher(otherDispatcher));

        assertTrue(shared.closedDispatchers.isEmpty());
        other.close();
        assertClosedOnce(otherDispatcher);
    }

    @Test
    void listenerIsCalledWithTheInstanceConnection() {
        InstanceNatsConnection instance = new InstanceNatsConnection(shared.connection);
        List<Connection> eventConnections = new CopyOnWriteArrayList<>();
        instance.asConnection().addConnectionListener((connection, type) -> eventConnections.add(connection));

        shared.fireConnectionEvent(ConnectionListener.Events.DISCONNECTED);

        assertEquals(1, eventConnections.size());
        assertSame(instance.asConnection(), eventConnections.getFirst());
    }

    @Test
    void closeRemovesTheListenersThisInstanceAdded() {
        InstanceNatsConnection closing = new InstanceNatsConnection(shared.connection);
        AtomicInteger events = new AtomicInteger();
        closing.asConnection().addConnectionListener((connection, type) -> events.incrementAndGet());

        closing.close();
        shared.fireConnectionEvent(ConnectionListener.Events.DISCONNECTED);

        assertEquals(0, events.get());
        assertTrue(shared.connectionListeners.isEmpty());
    }

    @Test
    void drainRemovesTheListenersThisInstanceAdded() throws Exception {
        InstanceNatsConnection draining = new InstanceNatsConnection(shared.connection);
        draining.asConnection().addConnectionListener((connection, type) -> { });

        draining.asConnection().drain(Duration.ofSeconds(1)).get();

        assertTrue(shared.connectionListeners.isEmpty());
    }

    @Test
    void removingAListenerKeepsTheSameListenerOfAnotherInstance() {
        InstanceNatsConnection removing = new InstanceNatsConnection(shared.connection);
        InstanceNatsConnection keeping = new InstanceNatsConnection(shared.connection);
        List<Connection> eventConnections = new CopyOnWriteArrayList<>();
        ConnectionListener listener = (connection, type) -> eventConnections.add(connection);
        removing.asConnection().addConnectionListener(listener);
        keeping.asConnection().addConnectionListener(listener);

        removing.asConnection().removeConnectionListener(listener);
        shared.fireConnectionEvent(ConnectionListener.Events.DISCONNECTED);

        assertEquals(List.of(keeping.asConnection()), eventConnections);
    }

    @Test
    void removingAListenerOnlyAnotherInstanceAddedKeepsIt() {
        InstanceNatsConnection removing = new InstanceNatsConnection(shared.connection);
        InstanceNatsConnection keeping = new InstanceNatsConnection(shared.connection);
        AtomicInteger events = new AtomicInteger();
        ConnectionListener listener = (connection, type) -> events.incrementAndGet();
        keeping.asConnection().addConnectionListener(listener);

        removing.asConnection().removeConnectionListener(listener);
        shared.fireConnectionEvent(ConnectionListener.Events.DISCONNECTED);

        assertEquals(1, events.get());
    }

    private void assertClosedOnce(Dispatcher dispatcher) {
        assertEquals(1, shared.closedDispatchers.size());
        assertSame(dispatcher, shared.closedDispatchers.getFirst());
    }

    /**
     * Records what the instance connections do to the connection they share. A subscription that is
     * unsubscribed twice throws, as in jnats. A dispatcher is not equal to itself, as the failover
     * manager's dispatcher once it is connected. Connection listeners are kept in a set and called with the
     * shared connection, as in jnats.
     */
    private static final class SharedConnection {
        private final List<Dispatcher> closedDispatchers = new CopyOnWriteArrayList<>();
        private final List<String> published = new CopyOnWriteArrayList<>();
        private final AtomicBoolean closed = new AtomicBoolean(false);
        private final AtomicInteger unsubscribeCalls = new AtomicInteger();
        private final Set<ConnectionListener> connectionListeners = ConcurrentHashMap.newKeySet();
        private final Connection connection = (Connection) Proxy.newProxyInstance(
                Connection.class.getClassLoader(),
                new Class<?>[]{Connection.class},
                (proxy, method, args) -> handleCall(method, args)
        );

        private Object handleCall(Method method, Object[] args) {
            return switch (method.getName()) {
                case "toString" -> "shared connection";
                case "getStatus" -> closed.get() ? Connection.Status.CLOSED : Connection.Status.CONNECTED;
                case "createDispatcher" -> newDispatcher();
                case "closeDispatcher" -> closedDispatchers.add((Dispatcher) args[0]);
                case "subscribe" -> newSubscription();
                case "publish" -> published.add((String) args[0]);
                case "close" -> closed.getAndSet(true);
                case "addConnectionListener" -> connectionListeners.add((ConnectionListener) args[0]);
                case "removeConnectionListener" -> connectionListeners.remove((ConnectionListener) args[0]);
                default -> throw new AssertionError("Unexpected call on the shared connection: " + method.getName());
            };
        }

        private void fireConnectionEvent(ConnectionListener.Events type) {
            for (ConnectionListener listener : connectionListeners) {
                listener.connectionEvent(connection, type, System.currentTimeMillis(), "nats://127.0.0.1:4222");
            }
        }

        private Subscription newSubscription() {
            AtomicBoolean active = new AtomicBoolean(true);
            return (Subscription) Proxy.newProxyInstance(
                    Subscription.class.getClassLoader(),
                    new Class<?>[]{Subscription.class},
                    (proxy, method, args) -> handleSubscriptionCall(active, method)
            );
        }

        private Object handleSubscriptionCall(AtomicBoolean active, Method method) {
            return switch (method.getName()) {
                case "isActive" -> active.get();
                case "unsubscribe" -> unsubscribe(active);
                default -> throw new AssertionError("Unexpected call on a subscription: " + method.getName());
            };
        }

        private Object unsubscribe(AtomicBoolean active) {
            unsubscribeCalls.incrementAndGet();
            if (!active.getAndSet(false)) {
                throw new IllegalStateException("This subscription is inactive.");
            }
            return null;
        }

        private static Dispatcher newDispatcher() {
            return (Dispatcher) Proxy.newProxyInstance(
                    Dispatcher.class.getClassLoader(),
                    new Class<?>[]{Dispatcher.class},
                    (dispatcher, method, args) -> handleDispatcherCall(dispatcher, method, args)
            );
        }

        private static Object handleDispatcherCall(Object dispatcher, Method method, Object[] args) {
            return switch (method.getName()) {
                case "hashCode" -> System.identityHashCode(dispatcher);
                case "equals" -> false;
                default -> throw new AssertionError("Unexpected call on a dispatcher: " + method.getName());
            };
        }
    }
}
