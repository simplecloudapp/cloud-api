package app.simplecloud.api.internal.nats;

import io.nats.client.Connection;
import io.nats.client.Nats;
import io.nats.client.Options;
import io.nats.client.impl.ErrorListenerLoggerImpl;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.SocketException;
import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeoutException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class NatsErrorListenerTest {

    private final RecordedLog defaultLog = RecordedLog.of(ErrorListenerLoggerImpl.class);
    private final NatsErrorListener errorListener = new NatsErrorListener();

    @AfterEach
    void stopRecording() {
        defaultLog.close();
    }

    @Test
    void connectionFailuresDoNotLookLikeErrors() {
        errorListener.exceptionOccurred(null, new IOException("Read channel closed."));
        errorListener.exceptionOccurred(null, new SocketException("Connection reset"));
        errorListener.exceptionOccurred(null, new TimeoutException("connection timed out"));
        errorListener.exceptionOccurred(null, new ExecutionException(new IOException("No INFO from the server")));
        errorListener.exceptionOccurred(null, new IllegalStateException("Max outgoing Ping count exceeded."));

        assertEquals(List.of(), defaultLog.getRecords());
    }

    @Test
    void anUnansweredLoginIsDescribedInWords() {
        errorListener.exceptionOccurred(null, new TimeoutException());

        assertEquals("the server did not answer in time", errorListener.getLastFailureReason());
    }

    @Test
    void otherExceptionsKeepTheDefaultLogging() {
        errorListener.exceptionOccurred(null, new IllegalStateException("A handler failed"));

        assertEquals(1, defaultLog.getRecords().size());
        String record = defaultLog.getRecords().getFirst();
        assertTrue(record.startsWith("SEVERE") && record.contains("A handler failed"), record);
    }

    @Test
    void serverErrorsKeepTheDefaultLoggingOnlyOnAnOpenConnection() throws Exception {
        assumeTrue(NatsServerProcess.isInstalled(), "put nats-server on the PATH to run the server error test");
        try (NatsServerProcess broker = NatsServerProcess.startOnFreePort();
             Connection connection = Nats.connect(broker.getUrl())) {
            errorListener.errorOccurred(connection, "Permissions Violation");
            assertEquals(1, defaultLog.getRecords().size());

            errorListener.errorOccurred(connection, "Stale Connection");
            connection.close();
            errorListener.errorOccurred(connection, "Authorization Violation");
            assertEquals(1, defaultLog.getRecords().size());
        }
    }

    @Test
    void connectionsUseNetworkInboxesAndTheSimpleCloudErrorListener() {
        NatsConnector connector = new NatsConnector(
                "nats://localhost:4222", "network", "secret"
        );
        Options options = connector.createOptions(errorListener);

        assertSame(errorListener, options.getErrorListener());
        assertEquals("network._INBOX.", options.getInboxPrefix());
        connector.shutdown();
    }

    @Test
    void aHealthyIdleConnectionReadsBeforeItsReadTimeout() {
        NatsConnector connector = new NatsConnector(
                "nats://localhost:4222", "network", "secret"
        );
        Options options = connector.createOptions(errorListener);

        assertTrue(options.getSocketReadTimeoutMillis() > 2 * options.getPingInterval().toMillis());
        connector.shutdown();
    }
}
