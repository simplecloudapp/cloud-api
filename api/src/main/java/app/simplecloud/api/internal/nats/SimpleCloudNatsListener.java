package app.simplecloud.api.internal.nats;

import io.nats.client.Connection;
import io.nats.client.ConnectionListener;
import io.nats.client.impl.ErrorListenerLoggerImpl;

import java.io.IOException;
import java.net.SocketException;
import java.util.logging.Level;
import java.util.logging.Logger;

final class SimpleCloudNatsListener extends ErrorListenerLoggerImpl implements ConnectionListener {

    private static final Logger LOGGER = Logger.getLogger(SimpleCloudNatsListener.class.getName());
    private static final String READ_CHANNEL_CLOSED = "Read channel closed.";
    private static final String CONNECTION_RESET = "Connection reset";

    private final NatsConnectionLifecycle lifecycle;

    SimpleCloudNatsListener(NatsConnectionLifecycle lifecycle) {
        this.lifecycle = lifecycle;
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
    public void connectionEvent(Connection connection, Events event) {
        String description;
        switch (event) {
            case DISCONNECTED -> description = "NATS connection interrupted; reconnecting automatically";
            case RECONNECTED -> description = "NATS connection restored";
            // jnats can still lose messages between RECONNECTED and RESUBSCRIBED.
            case RESUBSCRIBED -> description = "NATS subscriptions restored";
            default -> {
                return;
            }
        }
        boolean reported = lifecycle.reportConnectionChange(connection);
        if (reported) {
            LOGGER.fine(description);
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
