package app.simplecloud.api.internal.networkcopy;

import app.simplecloud.api.internal.nats.FakeNatsConnection;
import build.buf.gen.simplecloud.controller.v2.NetworkState;
import build.buf.gen.simplecloud.controller.v2.StateCopyMode;
import io.nats.client.impl.NatsMessage;
import okhttp3.OkHttpClient;
import okhttp3.mockwebserver.MockResponse;
import okhttp3.mockwebserver.MockWebServer;
import okio.Buffer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.time.Duration;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.Logger;

import static app.simplecloud.api.internal.networkcopy.StateMessages.buildPulseAtRevision5;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class NetworkStateSubscriberTest {
    private static final String NETWORK_ID = "0d000000-0000-4000-8000-000000000001";
    private static final String SUBJECT = NETWORK_ID + ".state.v1.";
    private final FakeNatsConnection nats = FakeNatsConnection.withoutRequests();
    private final TestClock clock = new TestClock();
    private final MockWebServer controller = new MockWebServer();
    private NetworkCopySynchronizer synchronizer;
    private NetworkCopy networkCopy;
    private NetworkStateSubscriber subscriber;

    @BeforeEach
    void setUp() throws IOException {
        controller.start();
        String url = "http://" + controller.getHostName() + ":" + controller.getPort();
        var loader = new NetworkSnapshotLoader(new OkHttpClient(), url, NETWORK_ID, "");
        networkCopy = new NetworkCopy(clock, nats, NetworkCopy.REVISION_WAIT_LIMIT);
        var loadPolicy = new SnapshotLoadPolicy(clock, new Random(1));
        synchronizer = new NetworkCopySynchronizer(networkCopy, loader, loadPolicy);
        subscriber = new NetworkStateSubscriber(NETWORK_ID, nats, networkCopy, synchronizer, clock);
    }

    @AfterEach
    void tearDown() throws IOException {
        subscriber.close();
        controller.close();
    }

    @Test
    void aNewCopyWaitsUntilTheSubscriberSkipsAnInvalidNetworkId() throws Exception {
        var firstRead = networkCopy.awaitReadMode();
        assertFalse(firstRead.isDone());

        var invalidSubscriber = new NetworkStateSubscriber("lobby-network", nats, networkCopy, synchronizer);
        invalidSubscriber.start(nats.connection());

        assertTrue(nats.subscribedSubjects().isEmpty());
        assertEquals(ReadMode.HTTP, firstRead.get(1, TimeUnit.SECONDS));
        assertEquals(ReadMode.HTTP, networkCopy.awaitReadMode().getNow(null));
    }

    @Test
    void closingWithoutADispatcherFinishesInitialization() {
        subscriber.close();

        assertEquals(ReadMode.HTTP, networkCopy.awaitReadMode().getNow(null));
    }

    @Test
    void closingBeforeTheFirstConnectionReleasesReadsAndSkipsTheLoad() throws Exception {
        subscriber.start(nats.connection());
        var firstRead = networkCopy.awaitReadMode();
        assertFalse(firstRead.isDone());

        subscriber.close();
        assertEquals(ReadMode.HTTP, firstRead.get(1, TimeUnit.SECONDS));

        controller.enqueue(new MockResponse().setResponseCode(204));
        subscriber.onFirstConnection();
        assertEquals(0, controller.getRequestCount());
    }

    @Test
    void upperCaseNetworkIdUsesLowerCaseSubjectsUntilClose() {
        var upperCaseSubscriber = new NetworkStateSubscriber(NETWORK_ID.toUpperCase(), nats, networkCopy, synchronizer);
        upperCaseSubscriber.start(nats.connection());
        assertEquals(Set.of(SUBJECT + "pulse", SUBJECT + "batch"), nats.subscribedSubjects());

        upperCaseSubscriber.close();
        assertTrue(nats.subscribedSubjects().isEmpty());
    }

    @Test
    void closeReturnsNormallyWhenTheConnectionIsAlreadyClosed() {
        subscriber.start(nats.connection());
        nats.close();

        assertDoesNotThrow(subscriber::close);
    }

    @Test
    void anInterruptionStopsLocalReadsBeforeTheNextPulse() throws InterruptedException {
        subscriber.start(nats.connection());
        deliverPulse();
        assertNotNull(networkCopy.findReadableContents());

        subscriber.onConnectionChanged();

        assertNull(networkCopy.findReadableContents());
    }

    @Test
    void aConnectionChangeInvalidatesTheSnapshotInFlight() throws Exception {
        subscriber.start(nats.connection());
        reportConnectionChangeBeforeSnapshotArrives();
        assertFalse(networkCopy.canAnswerReads());

        deliverPulse();
        assertTrue(networkCopy.canAnswerReads());
        assertEquals(2, controller.getRequestCount());
    }

    private void reportConnectionChangeBeforeSnapshotArrives() throws Exception {
        try (var threads = Executors.newVirtualThreadPerTaskExecutor()) {
            var pulse = threads.submit(() -> {
                deliver("pulse", buildPulseAtRevision5().toByteArray());
                return null;
            });
            try {
                var snapshotRequest = controller.takeRequest(5, TimeUnit.SECONDS);
                assertNotNull(snapshotRequest);
                var connectionChange = threads.submit(subscriber::onConnectionChanged);
                connectionChange.get(1, TimeUnit.SECONDS);
            } finally {
                controller.enqueue(snapshotResponse());
            }
            pulse.get(5, TimeUnit.SECONDS);
        }
    }

    @Test
    void anUnreadablePulseKeepsTheCopyButAnUnreadableBatchRequiresANewSnapshot() throws InterruptedException {
        subscriber.start(nats.connection());
        deliverPulse();

        deliverUnparsable("pulse");
        assertNotNull(networkCopy.findReadableContents());
        deliverUnparsable("batch");
        assertNull(networkCopy.findReadableContents());

        deliverPulse();
        assertEquals(2, controller.getRequestCount());
        assertEquals("start", controller.takeRequest().getHeader("X-SC-State-Load-Reason"));
        assertEquals("unreadable", controller.takeRequest().getHeader("X-SC-State-Load-Reason"));
    }

    @Test
    void messagesThatCannotBeParsedAreReportedAtMostOnceAMinute() throws InterruptedException {
        subscriber.start(nats.connection());
        List<LogRecord> warnings = new CopyOnWriteArrayList<>();
        Handler warningCollector = new Handler() {
            @Override
            public void publish(LogRecord logRecord) {
                if (logRecord.getLevel() == Level.WARNING) {
                    warnings.add(logRecord);
                }
            }

            @Override
            public void flush() {
            }

            @Override
            public void close() {
            }
        };
        Logger subscriberLogger = Logger.getLogger(NetworkStateSubscriber.class.getName());
        subscriberLogger.addHandler(warningCollector);
        try {
            deliverUnparsable("pulse");
            deliverUnparsable("batch");
            clock.advance(Duration.ofMinutes(1).minusNanos(1));
            deliverUnparsable("pulse");
            int warningsWithinAMinute = warnings.size();
            clock.advance(Duration.ofNanos(1));
            deliverUnparsable("batch");

            assertEquals(1, warningsWithinAMinute);
            assertEquals(2, warnings.size());
        } finally {
            subscriberLogger.removeHandler(warningCollector);
        }
    }

    private void deliverPulse() throws InterruptedException {
        controller.enqueue(snapshotResponse());
        deliver("pulse", buildPulseAtRevision5().toByteArray());
    }

    private MockResponse snapshotResponse() {
        NetworkState snapshot = NetworkState.newBuilder()
                .setCopyMode(StateCopyMode.STATE_COPY_MODE_ANSWER)
                .setHistoryId(1).setRevision(5).build();
        return new MockResponse().setBody(new Buffer().write(snapshot.toByteArray()));
    }

    private void deliverUnparsable(String action) throws InterruptedException {
        deliver(action, new byte[]{(byte) 0xFF, (byte) 0xFF});
    }

    private void deliver(String action, byte[] data) throws InterruptedException {
        String subject = SUBJECT + action;
        nats.deliver(subject, NatsMessage.builder().subject(subject).data(data).build());
    }
}
