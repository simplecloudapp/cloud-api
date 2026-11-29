package app.simplecloud.api.internal.nats;

import io.nats.client.Connection;
import io.nats.client.ConnectionListener;
import io.nats.client.Options;
import io.nats.client.impl.ErrorListenerLoggerImpl;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.SocketException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SimpleCloudNatsListenerTest {

    private static final Consumer<Connection> IGNORE_DISCONNECTS_AND_RECONNECTS = connection -> {
    };

    @Test
    void recognizesRoutineReadChannelClosure() {
        assertTrue(SimpleCloudNatsListener.isRoutineChannelClosure(
                new IOException("Read channel closed.")
        ));
    }

    @Test
    void recognizesRoutineConnectionReset() {
        assertTrue(SimpleCloudNatsListener.isRoutineChannelClosure(
                new SocketException("Connection reset")
        ));
    }

    @Test
    void doesNotHideOtherIoFailures() {
        assertFalse(SimpleCloudNatsListener.isRoutineChannelClosure(
                new IOException("Connection reset")
        ));
    }

    @Test
    void doesNotHideOtherSocketFailures() {
        assertFalse(SimpleCloudNatsListener.isRoutineChannelClosure(
                new SocketException("Network is unreachable")
        ));
    }

    @Test
    void doesNotHideUnrelatedExceptionsWithSameMessage() {
        assertFalse(SimpleCloudNatsListener.isRoutineChannelClosure(
                new IllegalStateException("Read channel closed.")
        ));
    }

    @Test
    void suppressesRoutineReadChannelClosureInsteadOfUsingDefaultErrorLogger() {
        List<LogRecord> records = captureDefaultErrorLogger(() ->
                new SimpleCloudNatsListener(IGNORE_DISCONNECTS_AND_RECONNECTS).exceptionOccurred(
                        null,
                        new IOException("Read channel closed.")
                )
        );

        assertTrue(records.isEmpty());
    }

    @Test
    void retainsDefaultLoggingForUnexpectedExceptions() {
        List<LogRecord> records = captureDefaultErrorLogger(() ->
                new SimpleCloudNatsListener(IGNORE_DISCONNECTS_AND_RECONNECTS).exceptionOccurred(
                        null,
                        new IOException("Unexpected transport failure")
                )
        );

        assertTrue(records.stream().anyMatch(record ->
                record.getLevel() == Level.SEVERE
                        && record.getMessage().contains("Unexpected transport failure")
        ));
    }

    @Test
    void failoverConnectionsUseNetworkInboxesAndSimpleCloudListeners() {
        SimpleCloudNatsListener listener = new SimpleCloudNatsListener(IGNORE_DISCONNECTS_AND_RECONNECTS);
        Options options = NatsFailoverConnectionManager.createOptions(
                "nats://localhost:4222",
                "network",
                "secret",
                listener,
                NatsThreads.JNATS_DEFAULT
        );

        assertSame(listener, options.getErrorListener());
        assertSame(listener, options.getConnectionListener());
        assertEquals("network._INBOX.", options.getInboxPrefix());
    }

    @Test
    void disconnectIsHandedToTheHandler() {
        AtomicReference<Connection> handedConnection = new AtomicReference<>();
        SimpleCloudNatsListener listener = new SimpleCloudNatsListener(handedConnection::set);
        Connection connection = FakeNatsConnection.withoutRequests().connection();

        listener.connectionEvent(connection, ConnectionListener.Events.DISCONNECTED);

        assertSame(connection, handedConnection.get());
    }

    @Test
    void reconnectIsHandedToTheHandler() {
        AtomicReference<Connection> handedConnection = new AtomicReference<>();
        SimpleCloudNatsListener listener = new SimpleCloudNatsListener(handedConnection::set);
        Connection connection = FakeNatsConnection.withoutRequests().connection();

        listener.connectionEvent(connection, ConnectionListener.Events.RECONNECTED);

        assertSame(connection, handedConnection.get());
    }

    @Test
    void resubscribeIsNotHandedToTheHandler() {
        AtomicReference<Connection> handedConnection = new AtomicReference<>();
        SimpleCloudNatsListener listener = new SimpleCloudNatsListener(handedConnection::set);
        Connection connection = FakeNatsConnection.withoutRequests().connection();

        listener.connectionEvent(connection, ConnectionListener.Events.RESUBSCRIBED);

        assertNull(handedConnection.get());
    }

    private static List<LogRecord> captureDefaultErrorLogger(Runnable action) {
        Logger logger = Logger.getLogger(ErrorListenerLoggerImpl.class.getName());
        List<LogRecord> records = new ArrayList<>();
        Handler handler = new Handler() {
            @Override
            public void publish(LogRecord record) {
                records.add(record);
            }

            @Override
            public void flush() {
            }

            @Override
            public void close() {
            }
        };

        Level previousLevel = logger.getLevel();
        boolean previousUseParentHandlers = logger.getUseParentHandlers();
        logger.setLevel(Level.ALL);
        logger.setUseParentHandlers(false);
        logger.addHandler(handler);
        try {
            action.run();
        } finally {
            logger.removeHandler(handler);
            logger.setUseParentHandlers(previousUseParentHandlers);
            logger.setLevel(previousLevel);
        }
        return records;
    }
}
