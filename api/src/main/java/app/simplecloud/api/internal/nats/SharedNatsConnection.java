package app.simplecloud.api.internal.nats;

import app.simplecloud.api.CloudApiException;
import app.simplecloud.api.event.Subscription;
import io.nats.client.Connection;
import io.nats.client.MessageHandler;
import org.jetbrains.annotations.Nullable;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

final class SharedNatsConnection {

    private final String url;
    private Map<Long, BoundDispatcher> dispatchers = new LinkedHashMap<>();
    private volatile @Nullable Connection current;
    private long nextDispatcherId;
    private boolean closed;

    SharedNatsConnection(String url) {
        this.url = url;
    }

    Connection.Status getStatus() {
        Connection connection = current;
        return connection == null ? Connection.Status.DISCONNECTED : connection.getStatus();
    }

    Connection requireConnection() {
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
        BoundDispatcher dispatcher = new BoundDispatcher(current);
        dispatcher.startDelivery();
        dispatchers.put(id, dispatcher);
        return id;
    }

    synchronized Subscription subscribe(long dispatcherId, String subject, MessageHandler handler) {
        requireOpen();
        BoundDispatcher dispatcher = dispatchers.get(dispatcherId);
        if (dispatcher == null) {
            throw new IllegalStateException("Dispatcher is closed");
        }
        NatsRegistration registration = dispatcher.subscribe(subject, handler);
        return () -> unsubscribe(dispatcherId, registration);
    }

    private synchronized void unsubscribe(long dispatcherId, NatsRegistration registration) {
        BoundDispatcher dispatcher = dispatchers.get(dispatcherId);
        if (dispatcher != null) {
            dispatcher.unsubscribe(registration);
        }
    }

    synchronized void closeDispatcher(long dispatcherId) {
        BoundDispatcher removed = dispatchers.remove(dispatcherId);
        if (removed != null) {
            removed.close();
        }
    }

    // Registration and cancellation use the same lock. A failed bind leaves the old dispatchers in place.
    // Returns the replaced connection, or empty if this is the first one.
    synchronized Optional<RetiredConnection> bindAndSwitch(Connection candidate) {
        requireOpen();
        Map<Long, BoundDispatcher> replacements = new LinkedHashMap<>();
        for (var entry : dispatchers.entrySet()) {
            replacements.put(entry.getKey(), entry.getValue().rebindTo(candidate));
        }
        Optional<RetiredConnection> previous = asRetired(current);
        dispatchers = replacements;
        // A handler on the new connection can send a reply as soon as it starts.
        current = candidate;
        for (BoundDispatcher dispatcher : dispatchers.values()) {
            dispatcher.startDelivery();
        }
        return previous;
    }

    /** Ends all use of NATS. Returns the last connection, or empty if none was ever established. */
    synchronized Optional<RetiredConnection> retire() {
        closed = true;
        return asRetired(current);
    }

    private static Optional<RetiredConnection> asRetired(@Nullable Connection connection) {
        return Optional.ofNullable(connection).map(RetiredConnection::new);
    }

    private void requireOpen() {
        if (closed) {
            throw new IllegalStateException("NATS has shut down");
        }
    }
}
