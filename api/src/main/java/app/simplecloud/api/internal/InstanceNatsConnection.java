package app.simplecloud.api.internal;

import io.nats.client.Connection;
import io.nats.client.ConnectionListener;
import io.nats.client.Dispatcher;
import io.nats.client.Subscription;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * The NATS connection of one {@code CloudApi} instance, on top of a connection that other instances
 * may share.
 *
 * <p>It remembers the dispatchers, subscriptions and connection listeners the instance adds. {@code close}
 * and {@code drain} close or remove only those, never the shared connection. {@code closeDispatcher} and
 * {@code removeConnectionListener} act only on what this instance added. A listener is called with this
 * connection, not the shared one. Once closed, {@code getStatus} returns {@code CLOSED}, {@code close} and
 * {@code drain} do nothing, and every other {@code Connection} method throws {@link IllegalStateException}.
 */
final class InstanceNatsConnection {

    private static final Logger LOGGER = Logger.getLogger(InstanceNatsConnection.class.getName());

    private final Connection sharedConnection;
    // A failover dispatcher delegates equals to its current broker dispatcher, so compare handles by identity.
    private final Set<Dispatcher> dispatchers = Collections.newSetFromMap(new IdentityHashMap<>());
    private final List<Subscription> subscriptions = new ArrayList<>();
    // Two instances can register the same listener. Each needs its own registration on the shared connection.
    private final Map<ConnectionListener, InstanceListener> listenerRegistrations = new IdentityHashMap<>();
    private final Connection connection;
    private boolean closed;

    InstanceNatsConnection(Connection sharedConnection) {
        this.sharedConnection = sharedConnection;
        this.connection = (Connection) Proxy.newProxyInstance(
                Connection.class.getClassLoader(),
                new Class<?>[]{Connection.class},
                this::handleCall
        );
    }

    Connection asConnection() {
        return connection;
    }

    // Hold the same lock as registration so nothing can be added during shutdown.
    synchronized void close() {
        closed = true;
        for (Dispatcher dispatcher : dispatchers) {
            closeDispatcherQuietly(dispatcher);
        }
        dispatchers.clear();
        for (Subscription subscription : subscriptions) {
            unsubscribeQuietly(subscription);
        }
        subscriptions.clear();
        for (ConnectionListener sharedListener : listenerRegistrations.values()) {
            sharedConnection.removeConnectionListener(sharedListener);
        }
        listenerRegistrations.clear();
    }

    private Object handleCall(Object proxy, Method method, Object[] args) throws Throwable {
        return switch (method.getName()) {
            case "hashCode" -> System.identityHashCode(proxy);
            case "equals" -> proxy == args[0];
            case "toString" -> "NATS connection of one CloudApi instance on " + sharedConnection;
            case "getStatus" -> getStatus();
            case "close" -> {
                close();
                yield null;
            }
            case "drain" -> {
                close();
                yield CompletableFuture.completedFuture(Boolean.TRUE);
            }
            case "subscribe" -> subscribe(method, args);
            case "createDispatcher" -> createDispatcher(method, args);
            case "closeDispatcher" -> {
                closeDispatcher((Dispatcher) args[0]);
                yield null;
            }
            case "addConnectionListener" -> {
                addConnectionListener((ConnectionListener) args[0]);
                yield null;
            }
            case "removeConnectionListener" -> {
                removeConnectionListener((ConnectionListener) args[0]);
                yield null;
            }
            default -> invokeUnlessClosed(method, args);
        };
    }

    private synchronized Connection.Status getStatus() {
        if (closed) {
            return Connection.Status.CLOSED;
        }
        return sharedConnection.getStatus();
    }

    private synchronized Subscription subscribe(Method method, Object[] args) throws Throwable {
        Subscription subscription = (Subscription) invokeUnlessClosed(method, args);
        subscriptions.add(subscription);
        return subscription;
    }

    private synchronized Dispatcher createDispatcher(Method method, Object[] args) throws Throwable {
        Dispatcher dispatcher = (Dispatcher) invokeUnlessClosed(method, args);
        dispatchers.add(dispatcher);
        return dispatcher;
    }

    private synchronized void closeDispatcher(Dispatcher dispatcher) {
        throwIfClosed();
        if (!dispatchers.contains(dispatcher)) {
            throw new IllegalArgumentException("The dispatcher was not created by this CloudApi instance");
        }
        sharedConnection.closeDispatcher(dispatcher);
        dispatchers.remove(dispatcher);
    }

    private synchronized void addConnectionListener(ConnectionListener listener) {
        throwIfClosed();
        InstanceListener registration = listenerRegistrations.get(listener);
        if (registration == null) {
            registration = new InstanceListener(listener);
        }
        sharedConnection.addConnectionListener(registration);
        listenerRegistrations.put(listener, registration);
    }

    private synchronized void removeConnectionListener(ConnectionListener listener) {
        throwIfClosed();
        InstanceListener registration = listenerRegistrations.get(listener);
        if (registration != null) {
            sharedConnection.removeConnectionListener(registration);
            listenerRegistrations.remove(listener);
        }
    }

    private void closeDispatcherQuietly(Dispatcher dispatcher) {
        try {
            sharedConnection.closeDispatcher(dispatcher);
        } catch (RuntimeException e) {
            // Thrown for a dispatcher that was drained already.
            LOGGER.log(Level.FINE, "Failed to close NATS dispatcher", e);
        }
    }

    private void unsubscribeQuietly(Subscription subscription) {
        if (!subscription.isActive()) {
            return;
        }
        try {
            subscription.unsubscribe();
        } catch (RuntimeException e) {
            // Thrown when the subscription ended between the check and the call.
            LOGGER.log(Level.FINE, "Failed to unsubscribe NATS subscription", e);
        }
    }

    private Object invokeUnlessClosed(Method method, Object[] args) throws Throwable {
        throwIfClosed();
        try {
            return method.invoke(sharedConnection, args);
        } catch (InvocationTargetException e) {
            throw e.getTargetException();
        }
    }

    private synchronized void throwIfClosed() {
        if (closed) {
            throw new IllegalStateException("NATS connection of a closed CloudApi instance");
        }
    }

    private final class InstanceListener implements ConnectionListener {
        private final ConnectionListener listener;

        InstanceListener(ConnectionListener listener) {
            this.listener = listener;
        }

        // jnats still requires the two-argument callback.
        @Override
        @SuppressWarnings("deprecation")
        public void connectionEvent(Connection ignored, Events type) {
            listener.connectionEvent(connection, type);
        }

        @Override
        public void connectionEvent(Connection ignored, Events type, Long time, String uriDetails) {
            listener.connectionEvent(connection, type, time, uriDetails);
        }
    }
}
