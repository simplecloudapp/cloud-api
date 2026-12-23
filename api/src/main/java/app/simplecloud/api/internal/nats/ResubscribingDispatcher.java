package app.simplecloud.api.internal.nats;

import app.simplecloud.api.event.Subscription;
import io.nats.client.Connection;
import io.nats.client.Connection.Status;
import io.nats.client.Dispatcher;
import io.nats.client.MessageHandler;
import org.jetbrains.annotations.Nullable;

import java.util.LinkedHashSet;
import java.util.Set;

/** Remembers its subscriptions and subscribes them again on every new connection. */
final class ResubscribingDispatcher implements NatsDispatcher {

    private final NatsConnectionHolder connectionHolder;
    private final Set<NatsSubscription> subscriptions = new LinkedHashSet<>();
    private boolean closed;

    // Changed under this object's lock. Handlers read it without the lock.
    private volatile @Nullable Connection connection;
    // Belongs to the connection. It has its own thread, so only the first subscription creates it.
    private @Nullable Dispatcher jnatsDispatcher;

    ResubscribingDispatcher(NatsConnectionHolder connectionHolder) {
        this.connectionHolder = connectionHolder;
    }

    @Override
    public synchronized Subscription subscribe(String subject, MessageHandler handler) {
        if (closed) {
            throw new IllegalStateException("NATS dispatcher is closed");
        }
        NatsSubscription subscription = new NatsSubscription(subject, handler, this);
        if (hasOpenConnection()) {
            startReceiving(subscription);
        }
        subscriptions.add(subscription);
        return subscription;
    }

    synchronized void remove(NatsSubscription subscription) {
        boolean wasSubscribed = subscriptions.remove(subscription);
        if (wasSubscribed && isReceiving()) {
            subscription.stopReceiving(jnatsDispatcher);
        }
    }

    synchronized void attach(Connection newConnection) {
        connection = newConnection;
        // A detach() on a full heap may have failed before it reached this dispatcher.
        jnatsDispatcher = null;
        for (NatsSubscription subscription : subscriptions) {
            startReceiving(subscription);
        }
    }

    synchronized void detach() {
        connection = null;
        jnatsDispatcher = null;
    }

    boolean isAttachedTo(Connection candidate) {
        return connection == candidate;
    }

    @Override
    public void close() {
        connectionHolder.remove(this);
        closeAndCancelSubscriptions();
    }

    private synchronized void closeAndCancelSubscriptions() {
        closed = true;
        for (NatsSubscription subscription : subscriptions) {
            subscription.cancel();
        }
        subscriptions.clear();
        if (isReceiving()) {
            closeJnatsDispatcher();
        }
        detach();
    }

    private void closeJnatsDispatcher() {
        try {
            connection.closeDispatcher(jnatsDispatcher);
        } catch (IllegalStateException | IllegalArgumentException alreadyClosed) {
            // jnats is closing the connection by itself, and closes its dispatchers first.
        }
    }

    private void startReceiving(NatsSubscription subscription) {
        if (jnatsDispatcher == null) {
            jnatsDispatcher = connection.createDispatcher();
        }
        subscription.startReceiving(jnatsDispatcher);
    }

    // jnats closes a connection by itself when the server rejects the login twice. It stops the connection's
    // dispatchers first. The manager then replaces the connection.
    private boolean hasOpenConnection() {
        return connection != null && connection.getStatus() != Status.CLOSED;
    }

    private boolean isReceiving() {
        return jnatsDispatcher != null && jnatsDispatcher.isActive();
    }
}
