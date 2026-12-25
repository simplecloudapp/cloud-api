package app.simplecloud.api.internal.nats;

import app.simplecloud.api.CloudApiException;
import io.nats.client.Connection;
import org.jetbrains.annotations.Nullable;

import java.util.LinkedHashSet;
import java.util.Set;

/** The current jnats connection, if there is one, and the dispatchers that move on to every new one. */
final class NatsConnectionHolder {

    private final String natsUrl;
    private final Set<ResubscribingDispatcher> dispatchers = new LinkedHashSet<>();
    private @Nullable Connection currentConnection;

    NatsConnectionHolder(String natsUrl) {
        this.natsUrl = natsUrl;
    }

    synchronized @Nullable Connection getCurrentConnection() {
        return currentConnection;
    }

    /** Returns a connection once all dispatchers have subscribed on it. */
    synchronized Connection awaitConnection() throws InterruptedException {
        while (currentConnection == null) {
            wait();
        }
        return currentConnection;
    }

    boolean isConnected() {
        Connection connection = getCurrentConnection();
        return connection != null && connection.getStatus() == Connection.Status.CONNECTED;
    }

    @Nullable NatsSession findSession() {
        Connection connection = getCurrentConnection();
        if (connection == null || connection.getStatus() != Connection.Status.CONNECTED) {
            return null;
        }
        return new NatsSession(connection, connection.getStatistics().getReconnects());
    }

    Connection requireConnection() {
        Connection connection = getCurrentConnection();
        if (connection == null || connection.getStatus() == Connection.Status.CLOSED) {
            throw new CloudApiException(CloudApiException.Reason.UNAVAILABLE,
                    "NATS connection to " + natsUrl + " is not established");
        }
        return connection;
    }

    // Sets the connection first, because a handler can reply as soon as it is subscribed.
    synchronized void attach(Connection connection) {
        currentConnection = connection;
        for (ResubscribingDispatcher dispatcher : dispatchers) {
            dispatcher.attach(connection);
        }
        notifyAll();
    }

    synchronized void detach() {
        currentConnection = null;
        for (ResubscribingDispatcher dispatcher : dispatchers) {
            dispatcher.detach();
        }
    }

    synchronized ResubscribingDispatcher openDispatcher() {
        ResubscribingDispatcher dispatcher = new ResubscribingDispatcher(this);
        dispatchers.add(dispatcher);
        if (currentConnection != null) {
            dispatcher.attach(currentConnection);
        }
        return dispatcher;
    }

    synchronized void remove(ResubscribingDispatcher dispatcher) {
        dispatchers.remove(dispatcher);
    }
}
