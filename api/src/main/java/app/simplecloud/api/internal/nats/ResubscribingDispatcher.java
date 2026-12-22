package app.simplecloud.api.internal.nats;

import app.simplecloud.api.event.Subscription;
import io.nats.client.Connection;
import io.nats.client.Dispatcher;
import io.nats.client.MessageHandler;
import org.jetbrains.annotations.Nullable;

import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

/** Remembers its subscriptions and subscribes them again on every new connection. */
final class ResubscribingDispatcher implements NatsDispatcher {

    private final SharedNatsConnection sharedConnection;
    private final Set<NatsSubscription> subscriptions = new LinkedHashSet<>();
    private boolean closed;

    // These belong to the current connection. A jnats dispatcher has its own thread, so only the first
    // subscription creates one.
    private final Map<NatsSubscription, io.nats.client.Subscription> jnatsSubscriptions = new LinkedHashMap<>();
    private @Nullable Connection connection;
    private @Nullable Dispatcher jnatsDispatcher;

    ResubscribingDispatcher(SharedNatsConnection sharedConnection) {
        this.sharedConnection = sharedConnection;
    }

    @Override
    public synchronized Subscription subscribe(String subject, MessageHandler handler) {
        if (closed) {
            throw new IllegalStateException("NATS dispatcher is closed");
        }
        NatsSubscription subscription = new NatsSubscription(subject, handler, this);
        if (connection != null) {
            startReceiving(subscription);
        }
        subscriptions.add(subscription);
        return subscription;
    }

    synchronized void remove(NatsSubscription subscription) {
        subscriptions.remove(subscription);
        io.nats.client.Subscription jnatsSubscription = jnatsSubscriptions.remove(subscription);
        if (jnatsSubscription != null) {
            stopReceiving(jnatsSubscription);
        }
    }

    synchronized void attach(Connection newConnection) {
        connection = newConnection;
        for (NatsSubscription subscription : subscriptions) {
            startReceiving(subscription);
        }
    }

    synchronized void detach() {
        connection = null;
        jnatsDispatcher = null;
        jnatsSubscriptions.clear();
    }

    @Override
    public void close() {
        sharedConnection.remove(this);
        closeAndCancelSubscriptions();
    }

    private synchronized void closeAndCancelSubscriptions() {
        closed = true;
        for (NatsSubscription subscription : subscriptions) {
            subscription.cancel();
        }
        subscriptions.clear();
        if (jnatsDispatcher != null) {
            closeJnatsDispatcher(jnatsDispatcher);
        }
        detach();
    }

    private void startReceiving(NatsSubscription subscription) {
        try {
            if (jnatsDispatcher == null) {
                jnatsDispatcher = connection.createDispatcher();
            }
            io.nats.client.Subscription jnatsSubscription =
                    jnatsDispatcher.subscribe(subscription.getSubject(), subscription::deliver);
            jnatsSubscriptions.put(subscription, jnatsSubscription);
        } catch (IllegalStateException failure) {
            // The manager replaces a closed connection, and the subscription starts on the next one.
            if (!isClosedByJnats()) {
                throw failure;
            }
        }
    }

    private void stopReceiving(io.nats.client.Subscription jnatsSubscription) {
        try {
            jnatsDispatcher.unsubscribe(jnatsSubscription);
        } catch (IllegalStateException failure) {
            if (!isClosedByJnats()) {
                throw failure;
            }
        }
    }

    private void closeJnatsDispatcher(Dispatcher dispatcher) {
        try {
            connection.closeDispatcher(dispatcher);
        } catch (IllegalStateException | IllegalArgumentException alreadyClosed) {
            // jnats closes its dispatchers together with the connection.
        }
    }

    // jnats stops its dispatchers shortly before it reports the connection as closed.
    private boolean isClosedByJnats() {
        boolean dispatcherStopped = jnatsDispatcher != null && !jnatsDispatcher.isActive();
        return dispatcherStopped || connection.getStatus() == Connection.Status.CLOSED;
    }
}
