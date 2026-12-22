package app.simplecloud.api.internal.nats;

import io.nats.client.Connection;
import io.nats.client.Connection.Status;
import io.nats.client.impl.ErrorListenerLoggerImpl;

import java.io.IOException;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeoutException;
import java.util.logging.Logger;

/**
 * Logs the errors that jnats reports about one connection. jnats reports every failed attempt to connect, so
 * connection failures are logged at a level that does not look like a failure. {@link NatsConnectionManager}
 * asks for the last one when it warns about the outage. All other errors keep jnats' default logging.
 */
final class NatsErrorLogger extends ErrorListenerLoggerImpl {

    private static final Logger LOGGER = Logger.getLogger(NatsErrorLogger.class.getName());

    // One side missed the pings of the other, for example because the machine slept.
    private static final String PINGS_UNANSWERED = "Max outgoing Ping count exceeded.";
    private static final String STALE_CONNECTION = "Stale Connection";

    // jnats reports on threads of its own.
    private volatile String lastConnectionFailure = "unknown reason";

    String getLastConnectionFailure() {
        return lastConnectionFailure;
    }

    @Override
    public void exceptionOccurred(Connection connection, Exception exception) {
        if (isConnectionFailure(exception)) {
            lastConnectionFailure = describe(exception);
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

    private static String describe(Exception connectionFailure) {
        if (connectionFailure instanceof TimeoutException) {
            return "the server did not answer in time";
        }
        return connectionFailure.toString();
    }

    // jnats reports what a message handler throws here too. A handler can't throw these checked exceptions.
    private static boolean isConnectionFailure(Exception exception) {
        return exception instanceof IOException
                || exception instanceof TimeoutException
                || exception instanceof ExecutionException
                || PINGS_UNANSWERED.equals(exception.getMessage());
    }
}
