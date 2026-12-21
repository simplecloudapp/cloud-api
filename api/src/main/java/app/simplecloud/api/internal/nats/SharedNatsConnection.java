package app.simplecloud.api.internal.nats;

import app.simplecloud.api.CloudApiException;
import app.simplecloud.api.event.Subscription;
import io.nats.client.Connection;
import io.nats.client.MessageHandler;

import java.util.LinkedHashMap;
import java.util.Map;

final class SharedNatsConnection {

    private final String url;
    private Map<Long, DispatcherSubscriptions> dispatchers = new LinkedHashMap<>();
    private volatile Connection current;
    private long nextDispatcherId;
    private boolean closed;

    SharedNatsConnection(String url) {
        this.url = url;
    }

    Connection.Status status() {
        Connection connection = current;
        return connection == null ? Connection.Status.DISCONNECTED : connection.getStatus();
    }

    Connection current() {
        Connection connection = current;
        if (connection == null) {
            throw new CloudApiException(CloudApiException.Reason.UNAVAILABLE,
                    "NATS connection to " + url + " is not established");
        }
        return connection;
    }

    synchronized long openDispatcher() {
        requireOpen();
        long id = nextDispatcherId++;
        DispatcherSubscriptions dispatcher = new DispatcherSubscriptions(current);
        dispatcher.startDelivery();
        dispatchers.put(id, dispatcher);
        return id;
    }

    synchronized Subscription subscribe(long dispatcherId, String subject, MessageHandler handler) {
        requireOpen();
        DispatcherSubscriptions dispatcher = dispatchers.get(dispatcherId);
        if (dispatcher == null) {
            throw new IllegalStateException("Dispatcher is closed");
        }
        NatsRegistration registration = dispatcher.subscribe(subject, handler);
        return () -> unsubscribe(dispatcherId, registration);
    }

    private synchronized void unsubscribe(long dispatcherId, NatsRegistration registration) {
        DispatcherSubscriptions dispatcher = dispatchers.get(dispatcherId);
        if (dispatcher != null) {
            dispatcher.unsubscribe(registration);
        }
    }

    synchronized void closeDispatcher(long dispatcherId) {
        DispatcherSubscriptions removed = dispatchers.remove(dispatcherId);
        if (removed != null) {
            removed.close();
        }
    }

    // Registration and cancellation use the same lock. A failed bind leaves the old dispatchers in place.
    synchronized PreviousConnection bindAndSwitch(Connection candidate) {
        requireOpen();
        Map<Long, DispatcherSubscriptions> replacements = new LinkedHashMap<>();
        for (var entry : dispatchers.entrySet()) {
            replacements.put(entry.getKey(), entry.getValue().bindTo(candidate));
        }
        PreviousConnection previous = new PreviousConnection(current);
        dispatchers = replacements;
        // A handler on the new connection can send a reply as soon as it starts.
        current = candidate;
        for (DispatcherSubscriptions dispatcher : dispatchers.values()) {
            dispatcher.startDelivery();
        }
        return previous;
    }

    synchronized PreviousConnection stopAcceptingConnections() {
        closed = true;
        return new PreviousConnection(current);
    }

    private void requireOpen() {
        if (closed) {
            throw new IllegalStateException("NATS has shut down");
        }
    }
}
