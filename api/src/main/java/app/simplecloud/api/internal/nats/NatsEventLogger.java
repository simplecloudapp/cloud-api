package app.simplecloud.api.internal.nats;

import io.nats.client.Connection;
import io.nats.client.ConnectionListener;
import io.nats.client.impl.ErrorListenerLoggerImpl;

import java.io.IOException;
import java.net.SocketException;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Logs what jnats reports about the connection. Interruptions that jnats recovers from by itself are
 * logged at a level that does not look like a failure. All other errors keep jnats' default logging.
 */
final class NatsEventLogger extends ErrorListenerLoggerImpl implements ConnectionListener {

    private static final Logger LOGGER = Logger.getLogger(NatsEventLogger.class.getName());
    private static final String READ_CHANNEL_CLOSED = "Read channel closed.";
    private static final String CONNECTION_RESET = "Connection reset";

    @Override
    public void exceptionOccurred(Connection connection, Exception exception) {
        if (isRoutineChannelClosure(exception)) {
            LOGGER.log(Level.FINE, "NATS transport channel closed; the client will reconnect automatically");
            return;
        }

        super.exceptionOccurred(connection, exception);
    }

    @Override
    public void connectionEvent(Connection connection, Events event) {
        switch (event) {
            case DISCONNECTED -> LOGGER.fine("NATS connection interrupted; reconnecting automatically");
            case RECONNECTED -> LOGGER.fine("NATS connection restored");
            default -> {
                // The connection manager already reports initial connections,
                // permanent closures, and subscription rebinding.
            }
        }
    }

    static boolean isRoutineChannelClosure(Exception exception) {
        return exception instanceof IOException && (
                READ_CHANNEL_CLOSED.equals(exception.getMessage())
                        || exception instanceof SocketException
                        && CONNECTION_RESET.equals(exception.getMessage())
        );
    }
}
