package app.simplecloud.api.internal.nats;

import io.nats.client.Connection;
import io.nats.client.Connection.Status;
import io.nats.client.impl.ErrorListenerLoggerImpl;

import java.io.IOException;
import java.util.concurrent.CancellationException;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeoutException;
import java.util.logging.Logger;

/**
 * Logs what jnats reports. jnats reports every failed attempt to connect, and {@link NatsConnectionManager}
 * reports the outage once. So connection failures are logged at a level that does not look like a failure.
 * All other errors keep jnats' default logging.
 */
final class NatsErrorLogger extends ErrorListenerLoggerImpl {

    private static final Logger LOGGER = Logger.getLogger(NatsErrorLogger.class.getName());

    // One side missed the pings of the other, for example because the machine slept.
    private static final String PINGS_UNANSWERED = "Max outgoing Ping count exceeded.";
    private static final String STALE_CONNECTION = "Stale Connection";

    @Override
    public void exceptionOccurred(Connection connection, Exception exception) {
        if (isConnectionFailure(exception)) {
            LOGGER.fine("NATS connection failed: " + exception);
        } else {
            super.exceptionOccurred(connection, exception);
        }
    }

    @Override
    public void errorOccurred(Connection connection, String error) {
        boolean loginFailed = connection.getStatus() != Status.CONNECTED;
        boolean connectionWentStale = STALE_CONNECTION.equals(error);
        if (loginFailed || connectionWentStale) {
            LOGGER.fine("NATS connection failed: " + error);
        } else {
            super.errorOccurred(connection, error);
        }
    }

    private static boolean isConnectionFailure(Exception exception) {
        return exception instanceof IOException
                || exception instanceof TimeoutException
                || exception instanceof ExecutionException
                || exception instanceof CancellationException
                || PINGS_UNANSWERED.equals(exception.getMessage());
    }
}
