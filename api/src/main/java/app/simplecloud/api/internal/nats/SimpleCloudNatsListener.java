package app.simplecloud.api.internal.nats;

import io.nats.client.Connection;
import io.nats.client.ConnectionListener;
import io.nats.client.Message;
import io.nats.client.impl.ErrorListenerLoggerImpl;

import java.io.IOException;
import java.net.SocketException;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicReference;
import java.util.logging.Level;
import java.util.logging.Logger;

final class SimpleCloudNatsListener extends ErrorListenerLoggerImpl implements ConnectionListener, NatsBrokerConnection {

    private static final Logger LOGGER = Logger.getLogger(SimpleCloudNatsListener.class.getName());
    private static final String READ_CHANNEL_CLOSED = "Read channel closed.";
    private static final String CONNECTION_RESET = "Connection reset";

    private final AtomicReference<Connection> currentConnection;
    private final List<NatsSubscriber> subscribers = new CopyOnWriteArrayList<>();

    SimpleCloudNatsListener(AtomicReference<Connection> currentConnection) {
        this.currentConnection = currentConnection;
    }

    void startSubscriber(NatsSubscriber subscriber, Connection connection) {
        subscribers.add(subscriber);
        try {
            subscriber.start(connection);
        } catch (RuntimeException | Error failure) {
            subscribers.remove(subscriber);
            subscriber.close();
            throw failure;
        }
    }

    void closeSubscribers() {
        for (NatsSubscriber subscriber : subscribers) {
            subscriber.close();
        }
        subscribers.clear();
    }

    @Override
    public boolean isConnected() {
        Connection connection = currentConnection.get();
        return connection != null && connection.getStatus() == Connection.Status.CONNECTED;
    }

    // Invalidate the old copy before readers can see a connected replacement.
    synchronized Connection switchTo(Connection connection) {
        Connection previous = currentConnection.get();
        if (previous != null) {
            reportConnectionChange();
        }
        currentConnection.set(connection);
        return previous;
    }

    @Override
    public synchronized boolean isFromCurrentConnection(Message message) {
        return message.getConnection() == currentConnection.get();
    }

    private void reportConnectionChange() {
        for (NatsSubscriber subscriber : subscribers) {
            subscriber.onConnectionChanged();
        }
    }

    @Override
    public void exceptionOccurred(Connection connection, Exception exception) {
        if (isRoutineChannelClosure(exception)) {
            LOGGER.log(Level.FINE, "NATS transport channel closed; the client will reconnect automatically");
            return;
        }

        super.exceptionOccurred(connection, exception);
    }

    @Override
    public synchronized void connectionEvent(Connection connection, Events event) {
        // A forced failover closes the old connection after installing its replacement.
        if (connection != currentConnection.get()) {
            return;
        }
        switch (event) {
            case DISCONNECTED -> LOGGER.fine("NATS connection interrupted; reconnecting automatically");
            case RECONNECTED -> LOGGER.fine("NATS connection restored");
            // jnats can still lose messages between RECONNECTED and RESUBSCRIBED.
            case RESUBSCRIBED -> LOGGER.fine("NATS subscriptions restored");
            default -> {
                return;
            }
        }
        reportConnectionChange();
    }

    static boolean isRoutineChannelClosure(Exception exception) {
        return exception instanceof IOException && (
                READ_CHANNEL_CLOSED.equals(exception.getMessage())
                        || exception instanceof SocketException
                        && CONNECTION_RESET.equals(exception.getMessage())
        );
    }
}
