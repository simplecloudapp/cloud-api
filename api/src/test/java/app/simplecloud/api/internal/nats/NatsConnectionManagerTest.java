package app.simplecloud.api.internal.nats;

import io.nats.client.impl.ErrorListenerLoggerImpl;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CancellationException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.logging.Handler;
import java.util.logging.LogRecord;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTimeout;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/** Runs against a nats-server of its own, so it needs nats-server on the PATH. */
class NatsConnectionManagerTest {

    private static final String SUBJECT = "subject";
    private static final Duration NEVER_IN_THIS_TEST = Duration.ofMinutes(5);
    private static final String CONNECTION_REFUSED = "java.net.ConnectException: Connection refused";
    private static final String CONNECTED = "INFO: Connected to NATS";

    private final Set<Thread> threadsBefore = Thread.getAllStackTraces().keySet();
    private final BlockingQueue<String> receivedMessages = new ArrayBlockingQueue<>(10);
    private final RecordedLog log = RecordedLog.of(NatsConnectionManager.class);
    private final RecordedLog jnatsLog = RecordedLog.of(ErrorListenerLoggerImpl.class);
    private NatsServerProcess broker;
    private NatsConnectionManager manager;
    private SharedConnectionNatsClient client;

    @BeforeEach
    void startBroker() throws Exception {
        assumeTrue(NatsServerProcess.isInstalled(), "put nats-server on the PATH to run the connection tests");
        broker = NatsServerProcess.startOnFreePort();
    }

    @AfterEach
    void stopBroker() throws Exception {
        log.close();
        jnatsLog.close();
        if (manager != null) {
            manager.close();
        }
        if (broker != null) {
            broker.close();
        }
    }

    @Test
    void aSubscriptionMadeBeforeTheFirstConnectionReceivesMessages() throws Exception {
        broker.kill();
        startManager(NEVER_IN_THIS_TEST);
        subscribe();
        log.awaitRecord(outageWarning(CONNECTION_REFUSED));

        broker.start();
        log.awaitRecord(CONNECTED);
        publish("first");

        assertReceived("first");
        assertEquals(2, log.getRecords().size());
        assertEquals(CONNECTED, log.getRecords().getLast());
        assertEquals(List.of(), jnatsLog.getRecords());
    }

    @Test
    void aMessageSentInAShortInterruptionArrivesAfterIt() throws Exception {
        startManager(NEVER_IN_THIS_TEST);
        subscribe();
        awaitConnected();

        interruptConnection();
        // jnats can lose what is sent after the connection breaks and before it tries to reconnect.
        closeNextConnectionAtOnce();
        publish("during the interruption");
        broker.start();

        assertReceived("during the interruption");
        assertEquals(List.of(), log.getRecords());
    }

    @Test
    void aMessageSentOnAReplacedConnectionNeverArrives() throws Exception {
        startManager(Duration.ofSeconds(1));
        subscribe();
        awaitConnected();

        interruptConnection();
        publish("before the replacement");
        log.awaitRecord(outageWarning("the connection was down for "));
        log.awaitRecord(outageWarning(CONNECTION_REFUSED));
        broker.start();
        log.awaitRecord(CONNECTED);
        publish("after the replacement");

        assertReceived("after the replacement");
        assertEquals(3, log.getRecords().size());
        assertEquals(CONNECTED, log.getRecords().getLast());
        assertEquals(List.of(), jnatsLog.getRecords());
    }

    @Test
    void aLoginThatIsRejectedFirstWorksOnceTheServerAcceptsIt() throws Exception {
        broker.kill();
        broker.start("--user", "network-1", "--pass", "another secret");
        startManager(NEVER_IN_THIS_TEST);
        subscribe();
        String warning = outageWarning("Authentication error connecting to NATS server: Authorization Violation");
        log.awaitRecord(warning);

        broker.kill();
        broker.start("--user", "network-1", "--pass", "secret");
        log.awaitRecord(CONNECTED);
        publish("accepted");

        assertReceived("accepted");
        assertEquals(List.of(warning, CONNECTED), log.getRecords());
        assertEquals(List.of(), jnatsLog.getRecords());
    }

    @Test
    void anExceptionFromAHandlerIsLogged() throws Exception {
        startManager(NEVER_IN_THIS_TEST);
        awaitConnected();
        client.openDispatcher().subscribe(SUBJECT, message -> {
            throw new CancellationException("from the handler");
        });
        publish("message");

        jnatsLog.awaitRecord("SEVERE: exceptionOccurred");
        assertTrue(jnatsLog.getRecords().getFirst().contains("from the handler"));
    }

    @Test
    void theWarningNamesAnUnknownHost() throws Exception {
        startManager("nats://nats.invalid:4222", NEVER_IN_THIS_TEST);

        log.awaitRecord("WARNING: No connection to NATS at nats://nats.invalid:4222, trying again until it works: "
                + "java.net.UnknownHostException: nats.invalid");
    }

    @Test
    void reasonsThatAlternateAreReportedOnce() throws Exception {
        String connectionClosed = "java.util.concurrent.ExecutionException: java.io.IOException: "
                + "Failed to read initial info message.";
        broker.kill();
        startManager(NEVER_IN_THIS_TEST);
        log.awaitRecord(outageWarning(CONNECTION_REFUSED));
        closeNextConnectionAtOnce();
        log.awaitRecord(outageWarning(connectionClosed));

        // The next attempt starts at once and is refused. The one after it is closed again.
        Thread.sleep(500);
        closeNextConnectionAtOnce();
        broker.start();
        log.awaitRecord(CONNECTED);

        assertEquals(3, log.getRecords().size(), log.getRecords().toString());
        assertEquals(CONNECTED, log.getRecords().getLast());
    }

    @Test
    void anErrorDoesNotEndTheReconnecting() throws Exception {
        broker.kill();
        AtomicBoolean errorThrown = new AtomicBoolean();
        Handler failingHandler = new FailingHandler(errorThrown);
        Logger logger = Logger.getLogger(NatsConnectionManager.class.getName());
        logger.addHandler(failingHandler);
        try {
            startManager(NEVER_IN_THIS_TEST);
            log.awaitRecord(outageWarning(CONNECTION_REFUSED));
            broker.start();
            awaitConnected();
        } finally {
            logger.removeHandler(failingHandler);
        }
        assertTrue(errorThrown.get(), "the test threw no error");
    }

    @Test
    void theNextOutageReportsItsReasonsAgain() throws Exception {
        broker.kill();
        startManager(Duration.ofSeconds(1));
        log.awaitRecord(outageWarning(CONNECTION_REFUSED));
        broker.start();
        log.awaitRecord(CONNECTED);
        log.getRecords().clear();

        broker.kill();

        log.awaitRecord(outageWarning("the connection was down for "));
        log.awaitRecord(outageWarning(CONNECTION_REFUSED));
    }

    @Test
    void closingAnOpenConnectionLeavesNoThreads() throws Exception {
        startManager(NEVER_IN_THIS_TEST);
        subscribe();
        awaitConnected();

        assertClosesQuicklyAndLeavesNoThreads();
    }

    @Test
    void closingAnInterruptedConnectionLeavesNoThreads() throws Exception {
        startManager(NEVER_IN_THIS_TEST);
        awaitConnected();
        interruptConnection();

        assertClosesQuicklyAndLeavesNoThreads();
    }

    @Test
    void closingBeforeTheFirstConnectionLeavesNoThreads() throws Exception {
        broker.kill();
        startManager(NEVER_IN_THIS_TEST);
        log.awaitRecord(outageWarning(CONNECTION_REFUSED));

        assertClosesQuicklyAndLeavesNoThreads();
    }

    private void startManager(Duration replaceConnectionAfter) {
        startManager(broker.getUrl(), replaceConnectionAfter);
    }

    private void startManager(String url, Duration replaceConnectionAfter) {
        manager = new NatsConnectionManager(url, "network-1", "secret", replaceConnectionAfter);
        client = manager.openClient();
        manager.start();
    }

    private String outageWarning(String reason) {
        return "WARNING: No connection to NATS at " + broker.getUrl() + ", trying again until it works: " + reason;
    }

    /** Stands in for the killed broker on its port until the manager has connected once. */
    private void closeNextConnectionAtOnce() throws Exception {
        int port = URI.create(broker.getUrl()).getPort();
        try (ServerSocket server = new ServerSocket(port, 0, InetAddress.getLoopbackAddress())) {
            server.setSoTimeout(10_000);
            server.accept().close();
        }
    }

    private void subscribe() {
        client.openDispatcher().subscribe(SUBJECT, message -> {
            String text = new String(message.getData(), StandardCharsets.UTF_8);
            receivedMessages.add(text);
        });
    }

    private void publish(String text) {
        client.publish(SUBJECT, text.getBytes(StandardCharsets.UTF_8));
    }

    private void awaitConnected() throws Exception {
        awaitConnectionState(true);
    }

    private void interruptConnection() throws Exception {
        broker.kill();
        awaitConnectionState(false);
    }

    private void awaitConnectionState(boolean connected) throws Exception {
        long deadline = System.nanoTime() + Duration.ofSeconds(20).toNanos();
        while (client.isConnected() != connected) {
            assertTrue(System.nanoTime() < deadline, "timed out waiting for connected=" + connected);
            Thread.sleep(10);
        }
    }

    private void assertReceived(String expected) throws Exception {
        assertEquals(expected, receivedMessages.poll(10, TimeUnit.SECONDS));
    }

    private void assertClosesQuicklyAndLeavesNoThreads() throws Exception {
        assertTimeout(Duration.ofSeconds(3), manager::close);

        long deadline = System.nanoTime() + Duration.ofSeconds(1).toNanos();
        while (!findNatsThreads().isEmpty() && System.nanoTime() < deadline) {
            Thread.sleep(10);
        }
        assertEquals(Set.of(), findNatsThreads());
    }

    private Set<Thread> findNatsThreads() {
        Set<Thread> natsThreads = new HashSet<>(Thread.getAllStackTraces().keySet());
        natsThreads.removeAll(threadsBefore);
        natsThreads.removeIf(thread -> !thread.getName().startsWith("simplecloud-nats"));
        return natsThreads;
    }

    /** Fails for the first record, like logging on a full heap. */
    private static final class FailingHandler extends Handler {

        private final AtomicBoolean errorThrown;

        FailingHandler(AtomicBoolean errorThrown) {
            this.errorThrown = errorThrown;
        }

        @Override
        public void publish(LogRecord record) {
            boolean isFirstRecord = errorThrown.compareAndSet(false, true);
            if (isFirstRecord) {
                throw new OutOfMemoryError("thrown by the test");
            }
        }

        @Override
        public void flush() {
        }

        @Override
        public void close() {
        }
    }
}
