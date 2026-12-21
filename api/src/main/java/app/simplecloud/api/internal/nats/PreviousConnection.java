package app.simplecloud.api.internal.nats;

import io.nats.client.Connection;

import java.time.Duration;
import java.util.Collection;
import java.util.logging.Level;
import java.util.logging.Logger;

record PreviousConnection(Connection connection, Collection<DispatcherSubscriptions> dispatchers) {

    private static final Logger LOGGER = Logger.getLogger(PreviousConnection.class.getName());
    private static final Duration FLUSH_BEFORE_CLOSE_TIMEOUT = Duration.ofSeconds(1);

    void drainDispatchers() {
        for (DispatcherSubscriptions group : dispatchers) {
            group.drain();
        }
    }

    void flushAndClose() {
        if (connection == null) {
            return;
        }
        flushIfConnected(connection);
        try {
            connection.close();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new RuntimeException(e);
        }
    }

    // jnats discards queued messages on close. A disconnected flush would just wait for a reconnect.
    static void flushIfConnected(Connection connection) {
        if (connection.getStatus() != Connection.Status.CONNECTED) {
            return;
        }
        try {
            connection.flush(FLUSH_BEFORE_CLOSE_TIMEOUT);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            LOGGER.warning("Interrupted while flushing NATS connection before close; unsent messages may be lost");
        } catch (Exception e) {
            LOGGER.log(Level.WARNING, "Failed to flush NATS connection before close; unsent messages may be lost", e);
        }
    }
}
