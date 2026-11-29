package app.simplecloud.api.internal.networkcopy;

import app.simplecloud.api.internal.nats.FakeNatsConnection;
import app.simplecloud.api.web.models.ModelsServerSummary;
import build.buf.gen.simplecloud.controller.v2.NetworkState;
import build.buf.gen.simplecloud.controller.v2.StateBatch;
import build.buf.gen.simplecloud.controller.v2.StatePulse;
import build.buf.gen.simplecloud.controller.v2.StateServer;
import build.buf.gen.simplecloud.controller.v2.StateServerGroup;
import build.buf.gen.simplecloud.controller.v2.StateServerMetrics;
import com.google.protobuf.ByteString;
import io.nats.client.Connection;
import io.nats.client.impl.NatsMessage;
import okhttp3.OkHttpClient;
import okhttp3.mockwebserver.Dispatcher;
import okhttp3.mockwebserver.MockResponse;
import okhttp3.mockwebserver.MockWebServer;
import okhttp3.mockwebserver.RecordedRequest;
import okio.Buffer;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.time.Duration;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import java.util.random.RandomGenerator;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTimeout;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;

class NetworkCopySynchronizerTest {

    private record SlowLoad(CountDownLatch started, CountDownLatch released) {
    }

    private enum Draw {
        LOWEST,
        MIDDLE,
        HIGHEST
    }

    // Draws the middle of the range unless a test queued other draws, so by default the fresh load comes after
    // 30 minutes.
    private static final class QueuedRandom implements RandomGenerator {
        private final Deque<Draw> queuedDraws = new ArrayDeque<>();

        @Override
        public long nextLong() {
            throw new UnsupportedOperationException("the synchronizer draws only from a range");
        }

        @Override
        public long nextLong(long origin, long bound) {
            Draw draw = queuedDraws.isEmpty() ? Draw.MIDDLE : queuedDraws.poll();
            return switch (draw) {
                case LOWEST -> origin;
                case MIDDLE -> origin + (bound - origin) / 2;
                case HIGHEST -> bound - 1;
            };
        }
    }

    private static final String NETWORK_ID = "0d000000-0000-4000-8000-000000000001";
    private static final String FIRST_SERVER_ID = "00000000-0000-4000-8000-000000000201";
    private static final String SECOND_SERVER_ID = "00000000-0000-4000-8000-000000000202";

    // Close to the end of the long range, so the tests of both limits cross the wrap, as System.nanoTime may.
    private final AtomicLong nanoTime = new AtomicLong(Long.MAX_VALUE - Duration.ofSeconds(10).toNanos());
    private final QueuedRandom random = new QueuedRandom();
    private MockWebServer controllerHttp;
    private volatile NetworkState servedSnapshot = buildSnapshot(1, 5, FIRST_SERVER_ID);
    private volatile int responseCode = 200;
    private volatile @Nullable SlowLoad slowLoad;
    private final FakeNatsConnection natsConnection = FakeNatsConnection.withoutRequests();
    private NetworkCopySynchronizer synchronizer;

    @BeforeEach
    void startControllerAndCreateSynchronizer() throws IOException {
        controllerHttp = new MockWebServer();
        controllerHttp.setDispatcher(new Dispatcher() {
            @Override
            public MockResponse dispatch(RecordedRequest request) throws InterruptedException {
                SlowLoad load = slowLoad;
                if (load != null) {
                    load.started().countDown();
                    load.released().await(5, TimeUnit.SECONDS);
                }
                Buffer snapshotBody = new Buffer().write(servedSnapshot.toByteArray());
                return new MockResponse()
                        .setResponseCode(responseCode)
                        .setBody(snapshotBody);
            }
        });
        controllerHttp.start();
        synchronizer = new NetworkCopySynchronizer(new OkHttpClient(), getControllerUrl(), NETWORK_ID, "network-password", nanoTime::get, random);
        synchronizer.start(natsConnection.connection());
    }

    @AfterEach
    void stopController() throws IOException {
        controllerHttp.close();
    }

    @Test
    void readsGoToTheControllerUntilTheFirstPulseLoads() throws InterruptedException {
        assertNull(synchronizer.currentContents());

        synchronizer.handlePulse(buildPulse(1, 5));

        assertNotNull(synchronizer.currentContents().findServerSummaryById(FIRST_SERVER_ID));
        RecordedRequest loadRequest = controllerHttp.takeRequest();
        assertEquals("/v0/network-state", loadRequest.getPath());
        assertEquals(NETWORK_ID, loadRequest.getHeader("X-Network-ID"));
        assertEquals("network-password", loadRequest.getHeader("X-Network-Credential"));
        assertEquals("application/x-protobuf", loadRequest.getHeader("Accept"));
    }

    @Test
    void pulseAtTheCopysRevisionOnlyTakesItsMetrics() {
        synchronizer.handlePulse(buildPulse(1, 5));
        StatePulse pulseWithMetrics = buildPulse(1, 5).toBuilder()
                .addMetrics(buildMetrics(FIRST_SERVER_ID, 6))
                .build();

        synchronizer.handlePulse(pulseWithMetrics);

        assertEquals(1, controllerHttp.getRequestCount());
        ModelsServerSummary serverSummary = synchronizer.currentContents().findServerSummaryById(FIRST_SERVER_ID);
        assertEquals(6, serverSummary.getPlayerCount());
    }

    @Test
    void pulseWithANewerRevisionLoads() {
        synchronizer.handlePulse(buildPulse(1, 5));
        servedSnapshot = buildSnapshot(1, 6, FIRST_SERVER_ID, SECOND_SERVER_ID);

        synchronizer.handlePulse(buildPulse(1, 6));

        assertEquals(2, controllerHttp.getRequestCount());
        assertNotNull(synchronizer.currentContents().findServerSummaryById(SECOND_SERVER_ID));
    }

    @Test
    void pulseWithAnotherEpochLoads() {
        synchronizer.handlePulse(buildPulse(1, 5));
        servedSnapshot = buildSnapshot(2, 5, SECOND_SERVER_ID);

        synchronizer.handlePulse(buildPulse(2, 5));

        assertEquals(2, controllerHttp.getRequestCount());
        assertEquals(2, synchronizer.currentContents().epoch());
    }

    @Test
    void pulseAtTheCopysRevisionLoadsAgainOnceTheLastLoadIsThirtyMinutesOld() {
        synchronizer.handlePulse(buildPulse(1, 5));

        advanceTime(Duration.ofMinutes(30).minusMillis(1));
        synchronizer.handlePulse(buildPulse(1, 5));
        assertEquals(1, controllerHttp.getRequestCount());

        advanceTime(Duration.ofMillis(1));
        synchronizer.handlePulse(buildPulse(1, 5));
        assertEquals(2, controllerHttp.getRequestCount());
    }

    @Test
    void eachLoadDrawsTheTimeToItsFreshLoadBetween25And35Minutes() {
        random.queuedDraws.add(Draw.LOWEST);
        random.queuedDraws.add(Draw.HIGHEST);
        synchronizer.handlePulse(buildPulse(1, 5));

        assertLoadsAgainOnlyAfter(Duration.ofMinutes(25));
        assertLoadsAgainOnlyAfter(Duration.ofMinutes(35));
    }

    @Test
    void batchThatFitsIsApplied() {
        synchronizer.handlePulse(buildPulse(1, 5));
        StateBatch fittingBatch = createBatchBuilder(1, 5, 6)
                .addServers(buildStateServer(SECOND_SERVER_ID))
                .build();

        synchronizer.handleBatch(fittingBatch);

        assertEquals(6, synchronizer.currentContents().revision());
        assertNotNull(synchronizer.currentContents().findServerSummaryById(SECOND_SERVER_ID));
    }

    @Test
    void batchThatStartsAfterTheCopyMakesItForgetItselfUntilTheNextPulseLoads() {
        synchronizer.handlePulse(buildPulse(1, 5));

        synchronizer.handleBatch(createBatchBuilder(1, 6, 7).build());
        assertNull(synchronizer.currentContents());

        synchronizer.handlePulse(buildPulse(1, 5));
        assertEquals(2, controllerHttp.getRequestCount());
        assertNotNull(synchronizer.currentContents());
    }

    @Test
    void batchThatCannotBeReadMakesTheCopyForgetItselfUntilTheNextPulseLoads() {
        synchronizer.handlePulse(buildPulse(1, 5));
        StateBatch unreadableBatch = createBatchBuilder(1, 5, 6)
                .addServerGroups(buildUnreadableStateServerGroup())
                .build();

        synchronizer.handleBatch(unreadableBatch);
        assertNull(synchronizer.currentContents());

        synchronizer.handlePulse(buildPulse(1, 5));
        assertEquals(2, controllerHttp.getRequestCount());
        assertNotNull(synchronizer.currentContents());
    }

    @Test
    void batchOfAnotherEpochMakesTheCopyForgetItself() {
        synchronizer.handlePulse(buildPulse(1, 5));

        synchronizer.handleBatch(createBatchBuilder(2, 5, 6).build());

        assertNull(synchronizer.currentContents());
    }

    @Test
    void batchTheCopyAlreadyHoldsIsIgnored() {
        synchronizer.handlePulse(buildPulse(1, 5));
        StateBatch alreadyAppliedBatch = createBatchBuilder(1, 3, 5)
                .addDeletedServerIds(toUuidBytes(FIRST_SERVER_ID))
                .build();

        synchronizer.handleBatch(alreadyAppliedBatch);

        assertNotNull(synchronizer.currentContents().findServerSummaryById(FIRST_SERVER_ID));
    }

    @Test
    void readsGoToTheControllerOnceNoPulseCameFor15Seconds() {
        synchronizer.handlePulse(buildPulse(1, 5));

        advanceTime(Duration.ofSeconds(15));
        assertNotNull(synchronizer.currentContents());

        advanceTime(Duration.ofMillis(1));
        assertNull(synchronizer.currentContents());

        synchronizer.handlePulse(buildPulse(1, 5));
        assertNotNull(synchronizer.currentContents());
    }

    @Test
    void pulseThatTurnsAnswersOffForgetsTheCopyAndNeverLoads() {
        synchronizer.handlePulse(buildPulse(1, 5));
        StatePulse answersOffPulse = buildPulse(1, 5).toBuilder()
                .setCopiesMayAnswer(false)
                .build();

        synchronizer.handlePulse(answersOffPulse);
        synchronizer.handlePulse(answersOffPulse);

        assertNull(synchronizer.currentContents());
        assertEquals(1, controllerHttp.getRequestCount());
    }

    @Test
    void snapshotThatCannotBeReadIsForgottenAndLoadedAgainFiveSecondsLater() {
        servedSnapshot = buildSnapshot(1, 5, FIRST_SERVER_ID).toBuilder()
                .addServerGroups(buildUnreadableStateServerGroup())
                .build();

        synchronizer.handlePulse(buildPulse(1, 5));
        assertNull(synchronizer.currentContents());

        servedSnapshot = buildSnapshot(1, 5, FIRST_SERVER_ID);
        advanceTime(Duration.ofSeconds(5));
        synchronizer.handlePulse(buildPulse(1, 5));
        assertNotNull(synchronizer.currentContents());
    }

    @Test
    void failedLoadIsTriedAgainAfterFiveSecondsAndThenAfterTenSeconds() {
        responseCode = 500;

        synchronizer.handlePulse(buildPulse(1, 5));
        assertEquals(1, controllerHttp.getRequestCount());

        assertLoadsAgainOnlyAfter(Duration.ofSeconds(5));
        assertLoadsAgainOnlyAfter(Duration.ofSeconds(10));
    }

    @Test
    void delayBetweenFailedLoadsDoublesUpToFiveMinutes() {
        responseCode = 500;
        synchronizer.handlePulse(buildPulse(1, 5));
        List<Duration> expectedDelays = List.of(
                Duration.ofSeconds(5),
                Duration.ofSeconds(10),
                Duration.ofSeconds(20),
                Duration.ofSeconds(40),
                Duration.ofSeconds(80),
                Duration.ofSeconds(160),
                Duration.ofMinutes(5),
                Duration.ofMinutes(5)
        );

        for (Duration expectedDelay : expectedDelays) {
            assertLoadsAgainOnlyAfter(expectedDelay);
        }
    }

    @Test
    void successfulLoadResetsTheDelayBetweenFailedLoads() {
        responseCode = 500;
        synchronizer.handlePulse(buildPulse(1, 5));
        advanceTime(Duration.ofSeconds(5));
        responseCode = 200;
        synchronizer.handlePulse(buildPulse(1, 5));
        assertNotNull(synchronizer.currentContents());

        responseCode = 500;
        synchronizer.handlePulse(buildPulse(1, 6));

        assertEquals(3, controllerHttp.getRequestCount());
        assertLoadsAgainOnlyAfter(Duration.ofSeconds(5));
    }

    @Test
    void failedFreshLoadKeepsTheCopyAnswering() {
        synchronizer.handlePulse(buildPulse(1, 5));
        advanceTime(Duration.ofMinutes(30));
        responseCode = 500;

        synchronizer.handlePulse(buildPulse(1, 5));

        assertEquals(2, controllerHttp.getRequestCount());
        assertNotNull(synchronizer.currentContents());
    }

    @Test
    void freshSnapshotWhoseContentsCannotBeBuiltKeepsTheCopyAsItWas() {
        synchronizer.handlePulse(buildPulse(1, 5));
        advanceTime(Duration.ofMinutes(30));
        StateServer serverInAnUnknownState = buildStateServer(SECOND_SERVER_ID).toBuilder()
                .setState("HIBERNATING")
                .build();
        servedSnapshot = buildSnapshot(1, 5, FIRST_SERVER_ID).toBuilder()
                .addServers(serverInAnUnknownState)
                .build();

        synchronizer.handlePulse(buildPulse(1, 5));
        synchronizer.handleBatch(createBatchBuilder(1, 5, 6).build());

        assertEquals(2, controllerHttp.getRequestCount());
        assertEquals(6, synchronizer.currentContents().revision());
    }

    @Test
    void pulseWhileAFailedFreshLoadWaitsTakesItsMetrics() {
        synchronizer.handlePulse(buildPulse(1, 5));
        advanceTime(Duration.ofMinutes(30));
        responseCode = 500;
        synchronizer.handlePulse(buildPulse(1, 5));
        StatePulse pulseWithMetrics = buildPulse(1, 5).toBuilder()
                .addMetrics(buildMetrics(FIRST_SERVER_ID, 6))
                .build();
        advanceTime(Duration.ofSeconds(1));

        synchronizer.handlePulse(pulseWithMetrics);

        assertEquals(2, controllerHttp.getRequestCount());
        ModelsServerSummary serverSummary = synchronizer.currentContents().findServerSummaryById(FIRST_SERVER_ID);
        assertEquals(6, serverSummary.getPlayerCount());
    }

    @Test
    void failedFreshLoadIsTriedAgainAfterFiveSecondsAndThenAfterTenSeconds() {
        synchronizer.handlePulse(buildPulse(1, 5));
        advanceTime(Duration.ofMinutes(30));
        responseCode = 500;
        synchronizer.handlePulse(buildPulse(1, 5));

        assertLoadsAgainOnlyAfter(Duration.ofSeconds(5));
        assertLoadsAgainOnlyAfter(Duration.ofSeconds(10));
        assertNotNull(synchronizer.currentContents());
    }

    @Test
    void failedLoadForAPulseAheadOfTheCopyStopsAnswersAndIsTriedAgainAfterFiveSeconds() {
        synchronizer.handlePulse(buildPulse(1, 5));
        responseCode = 500;

        synchronizer.handlePulse(buildPulse(1, 6));
        assertNull(synchronizer.currentContents());

        assertLoadsAgainOnlyAfter(Duration.ofSeconds(5));
    }

    @Test
    void refusedLoadIsNeverTriedAgain() {
        responseCode = 403;

        synchronizer.handlePulse(buildPulse(1, 5));
        synchronizer.handlePulse(buildPulse(1, 5));

        assertNull(synchronizer.currentContents());
        assertEquals(1, controllerHttp.getRequestCount());
    }

    @Test
    void networkIdThatIsNoUuidNeverSubscribes() {
        FakeNatsConnection natsConnection = FakeNatsConnection.withoutRequests();
        NetworkCopySynchronizer synchronizerWithNonUuidId = new NetworkCopySynchronizer(new OkHttpClient(), getControllerUrl(), "lobby-network", "", nanoTime::get, random);

        synchronizerWithNonUuidId.start(natsConnection.connection());

        assertEquals(Set.of(), natsConnection.subscribedSubjects());
    }

    @Test
    void pulseOnTheLowerCaseSubjectReachesASynchronizerOfAnUpperCaseNetworkId() throws InterruptedException {
        FakeNatsConnection natsConnection = FakeNatsConnection.withoutRequests();
        NetworkCopySynchronizer upperCaseSynchronizer = new NetworkCopySynchronizer(new OkHttpClient(), getControllerUrl(), NETWORK_ID.toUpperCase(), "", nanoTime::get, random);
        upperCaseSynchronizer.start(natsConnection.connection());
        String subject = NETWORK_ID + ".state.v1.pulse";
        byte[] pulseBytes = buildPulse(1, 5).toByteArray();
        NatsMessage pulseMessage = NatsMessage.builder()
                .subject(subject)
                .data(pulseBytes)
                .build();

        natsConnection.deliver(subject, pulseMessage);

        assertNotNull(upperCaseSynchronizer.currentContents());
    }

    @Test
    void serversOfACopyOfAnUpperCaseNetworkIdShowTheLowerCaseId() {
        NetworkCopySynchronizer upperCaseSynchronizer = new NetworkCopySynchronizer(new OkHttpClient(), getControllerUrl(), NETWORK_ID.toUpperCase(), "", nanoTime::get, random);
        upperCaseSynchronizer.start(FakeNatsConnection.withoutRequests().connection());

        upperCaseSynchronizer.handlePulse(buildPulse(1, 5));

        NetworkContents contents = upperCaseSynchronizer.currentContents();
        ModelsServerSummary summary = contents.findServerSummaryById(FIRST_SERVER_ID);
        assertEquals(NETWORK_ID, summary.getNetworkId());
    }

    @Test
    void waitForARevisionReturnsOnceABatchBringsIt() {
        synchronizer.handlePulse(buildPulse(1, 5));
        StateBatch writeBatch = createBatchBuilder(1, 5, 6)
                .addServers(buildStateServer(SECOND_SERVER_ID))
                .build();
        Thread.ofVirtual().start(() -> applyLater(writeBatch));

        synchronizer.awaitAndRequireRevision(new StateRevision(1, 6));

        assertEquals(6, synchronizer.currentContents().revision());
    }

    @Test
    void waitForNoRevisionReturnsAtOnce() {
        synchronizer.handlePulse(buildPulse(1, 5));

        assertTimeout(Duration.ofSeconds(1), () -> synchronizer.awaitAndRequireRevision(null));
    }

    @Test
    void waitForARevisionReturnsAtOnceWhileReadsGoToTheController() {
        StateRevision revision = new StateRevision(1, 6);

        assertTimeout(Duration.ofSeconds(1), () -> synchronizer.awaitAndRequireRevision(revision));
    }

    @Test
    @Timeout(10)
    void waitThatGivesUpAfterThreeSecondsStopsAnswersUntilTheCopyHoldsTheRevision() {
        synchronizer.handlePulse(buildPulse(1, 5));
        StateRevision missingRevision = new StateRevision(1, 6);
        Duration shortestWait = Duration.ofSeconds(3);
        Duration longestWait = Duration.ofSeconds(5);
        long startNanos = System.nanoTime();

        synchronizer.awaitAndRequireRevision(missingRevision);

        Duration waited = Duration.ofNanos(System.nanoTime() - startNanos);
        assertTrue(waited.compareTo(shortestWait) >= 0, "waited " + waited);
        assertTrue(waited.compareTo(longestWait) <= 0, "waited " + waited);
        assertNull(synchronizer.currentContents());
        assertTimeout(Duration.ofSeconds(1), () -> synchronizer.awaitAndRequireRevision(missingRevision));

        synchronizer.handleBatch(createBatchBuilder(1, 5, 6).build());
        assertEquals(6, synchronizer.currentContents().revision());
    }

    @Test
    void knownRevisionOfAnOlderEpochDoesNotStopAnswers() {
        servedSnapshot = buildSnapshot(2, 5, FIRST_SERVER_ID);
        synchronizer.handlePulse(buildPulse(2, 5));
        StateRevision revisionOfAnOlderEpoch = new StateRevision(1, 9);

        assertTimeout(Duration.ofSeconds(1), () -> synchronizer.awaitAndRequireRevision(revisionOfAnOlderEpoch));

        assertNotNull(synchronizer.currentContents());
    }

    @Test
    void knownRevisionOfANewerEpochStopsAnswersUntilTheCopyLoadsThatEpoch() {
        synchronizer.handlePulse(buildPulse(1, 5));
        StateRevision writeAfterTheSwitchover = new StateRevision(2, 3);

        waitUntilTheInterruptEndsTheWait(writeAfterTheSwitchover);
        assertNull(synchronizer.currentContents());

        servedSnapshot = buildSnapshot(2, 3, FIRST_SERVER_ID);
        synchronizer.handlePulse(buildPulse(2, 3));
        assertEquals(2, synchronizer.currentContents().epoch());
    }

    @Test
    void revisionOfAnOlderEpochDoesNotLowerTheKnownRevision() {
        servedSnapshot = buildSnapshot(2, 5, FIRST_SERVER_ID);
        synchronizer.handlePulse(buildPulse(2, 5));
        waitUntilTheInterruptEndsTheWait(new StateRevision(2, 7));

        synchronizer.awaitAndRequireRevision(new StateRevision(1, 9));

        assertNull(synchronizer.currentContents());
    }

    @Test
    void readsGoToTheControllerWhileTheConnectionIsDown() {
        synchronizer.handlePulse(buildPulse(1, 5));

        natsConnection.setStatus(Connection.Status.RECONNECTING);

        assertNull(synchronizer.currentContents());
    }

    @Test
    void loadDuringAnOutageDoesNotAnswerOnceTheConnectionIsBack() {
        synchronizer.handlePulse(buildPulse(1, 5));
        StatePulse pulseQueuedBeforeTheOutage = buildPulse(1, 5);
        disconnect();
        synchronizer.handlePulse(pulseQueuedBeforeTheOutage);
        assertEquals(2, controllerHttp.getRequestCount());

        natsConnection.setStatus(Connection.Status.CONNECTED);

        assertNull(synchronizer.currentContents());
    }

    @Test
    void pulseAfterALoadDuringAnOutageLoadsAgainBeforeTheReconnectIsReported() {
        synchronizer.handlePulse(buildPulse(1, 5));
        StatePulse firstPulseQueuedBeforeTheOutage = buildPulse(1, 5);
        StatePulse secondPulseQueuedBeforeTheOutage = buildPulse(1, 5);
        disconnect();
        synchronizer.handlePulse(firstPulseQueuedBeforeTheOutage);
        servedSnapshot = buildSnapshot(1, 6, FIRST_SERVER_ID, SECOND_SERVER_ID);
        natsConnection.setStatus(Connection.Status.CONNECTED);

        synchronizer.handlePulse(secondPulseQueuedBeforeTheOutage);

        assertEquals(3, controllerHttp.getRequestCount());
        assertNotNull(synchronizer.currentContents().findServerSummaryById(SECOND_SERVER_ID));
    }

    @Test
    void interruptionStopsAnswersAtOnce() {
        synchronizer.handlePulse(buildPulse(1, 5));

        synchronizer.stopAnsweringUntilNextPulseLoads();

        assertNull(synchronizer.currentContents());
    }

    @Test
    void pulseAtTheCopysRevisionQueuedBeforeAnInterruptionLoadsTheChangeTheInterruptionLost() {
        synchronizer.handlePulse(buildPulse(1, 5));
        StatePulse pulseQueuedBeforeTheInterruption = buildPulse(1, 5);
        servedSnapshot = buildSnapshot(1, 6, FIRST_SERVER_ID, SECOND_SERVER_ID);
        synchronizer.stopAnsweringUntilNextPulseLoads();

        synchronizer.handlePulse(pulseQueuedBeforeTheInterruption);

        assertEquals(2, controllerHttp.getRequestCount());
        assertNotNull(synchronizer.currentContents().findServerSummaryById(SECOND_SERVER_ID));
    }

    @Test
    void pulseAfterTheReconnectLoadsAgainAfterALoadDuringTheInterruption() {
        synchronizer.handlePulse(buildPulse(1, 5));
        StatePulse firstQueuedPulse = buildPulse(1, 5);
        StatePulse secondQueuedPulse = buildPulse(1, 5);
        Runnable disconnect = synchronizer::stopAnsweringUntilNextPulseLoads;
        Runnable reconnect = synchronizer::stopAnsweringUntilNextPulseLoads;
        disconnect.run();
        synchronizer.handlePulse(firstQueuedPulse);
        servedSnapshot = buildSnapshot(1, 6, FIRST_SERVER_ID, SECOND_SERVER_ID);

        reconnect.run();
        synchronizer.handlePulse(secondQueuedPulse);

        assertEquals(3, controllerHttp.getRequestCount());
        assertNotNull(synchronizer.currentContents().findServerSummaryById(SECOND_SERVER_ID));
    }

    @Test
    @Timeout(10)
    void pulseThatWasLoadingWhenTheInterruptionCameDoesNotAnswerAgain() throws InterruptedException {
        synchronizer.handlePulse(buildPulse(1, 5));
        servedSnapshot = buildSnapshot(1, 6, FIRST_SERVER_ID);

        handlePulseDuringSlowLoad(buildPulse(1, 6), () ->
                assertTimeoutPreemptively(Duration.ofSeconds(1), synchronizer::stopAnsweringUntilNextPulseLoads));

        assertNull(synchronizer.currentContents());
        synchronizer.handlePulse(buildPulse(1, 6));
        assertEquals(6, synchronizer.currentContents().revision());
    }

    @Test
    @Timeout(10)
    void pulseThatWaitedForTheLockWhenTheInterruptionCameDoesNotAnswerAgain() throws InterruptedException {
        synchronizer.handlePulse(buildPulse(1, 5));
        servedSnapshot = buildSnapshot(1, 6, FIRST_SERVER_ID);
        AtomicReference<Thread> waitingPulseThread = new AtomicReference<>();

        handlePulseDuringSlowLoad(buildPulse(1, 6), () -> {
            Thread pulseThread = Thread.ofPlatform().start(() -> synchronizer.handlePulse(buildPulse(1, 6)));
            waitingPulseThread.set(pulseThread);
            waitUntilBlocked(pulseThread);
            synchronizer.stopAnsweringUntilNextPulseLoads();
        });
        waitingPulseThread.get().join();

        assertNull(synchronizer.currentContents());
    }

    @Test
    @Timeout(10)
    void pulseAheadOfTheCopyStopsAnswersBeforeItsLoad() throws InterruptedException {
        synchronizer.handlePulse(buildPulse(1, 5));
        servedSnapshot = buildSnapshot(1, 6, FIRST_SERVER_ID);

        handlePulseDuringSlowLoad(buildPulse(1, 6), () -> assertNull(synchronizer.currentContents()));

        assertEquals(6, synchronizer.currentContents().revision());
    }

    @Test
    @Timeout(10)
    void pulseOfAnotherEpochStopsAnswersBeforeItsLoad() throws InterruptedException {
        synchronizer.handlePulse(buildPulse(1, 5));
        servedSnapshot = buildSnapshot(2, 5, FIRST_SERVER_ID);

        handlePulseDuringSlowLoad(buildPulse(2, 5), () -> assertNull(synchronizer.currentContents()));

        assertEquals(2, synchronizer.currentContents().epoch());
    }

    @Test
    @Timeout(10)
    void freshLoadAfterThirtyMinutesKeepsAnsweringWhileItLoads() throws InterruptedException {
        synchronizer.handlePulse(buildPulse(1, 5));
        advanceTime(Duration.ofMinutes(30).minusMillis(1));
        synchronizer.handlePulse(buildPulse(1, 5));
        advanceTime(Duration.ofMillis(1));

        handlePulseDuringSlowLoad(buildPulse(1, 5), () -> assertNotNull(synchronizer.currentContents()));

        assertEquals(2, controllerHttp.getRequestCount());
    }

    @Test
    void readThatAPulseOvertakesDoesNotJudgeOlderContentsByThatPulse() {
        synchronizer.handlePulse(buildPulse(1, 5));
        advanceTime(Duration.ofSeconds(16));
        servedSnapshot = buildSnapshot(1, 6, FIRST_SERVER_ID);
        synchronizer.betweenPulseAndContents = () -> {
            synchronizer.betweenPulseAndContents = () -> {
            };
            synchronizer.handlePulse(buildPulse(1, 6));
        };

        NetworkContents contents = synchronizer.currentContents();

        boolean answeredFromBeforeThePulse = contents != null && contents.revision() == 5;
        assertFalse(answeredFromBeforeThePulse);
    }

    @Test
    void readDuringAPulseDoesNotJudgeTheContentsBeforeItByThatPulse() {
        synchronizer.handlePulse(buildPulse(1, 5));
        advanceTime(Duration.ofSeconds(16));
        StatePulse pulseWithMetrics = buildPulse(1, 5).toBuilder()
                .addMetrics(buildMetrics(FIRST_SERVER_ID, 6))
                .build();
        AtomicReference<NetworkContents> contentsReadDuringPulse = new AtomicReference<>();
        synchronizer.betweenPulseAndContents = () -> {
            synchronizer.betweenPulseAndContents = () -> {
            };
            contentsReadDuringPulse.set(synchronizer.currentContents());
        };

        synchronizer.handlePulse(pulseWithMetrics);

        NetworkContents contents = contentsReadDuringPulse.get();
        boolean answeredFromBeforeThePulse = contents != null
                && contents.findServerSummaryById(FIRST_SERVER_ID).getPlayerCount() == 0;
        assertFalse(answeredFromBeforeThePulse);
    }

    @Test
    void closeReturnsNormallyWhenTheNatsConnectionIsAlreadyClosed() {
        natsConnection.close();

        assertDoesNotThrow(synchronizer::close);
    }

    @Test
    void neverStartedSynchronizerNeverHasContents() {
        assertNull(NetworkCopySynchronizer.createNeverStarted().currentContents());
    }

    private void assertLoadsAgainOnlyAfter(Duration delay) {
        int requestCountBefore = controllerHttp.getRequestCount();
        advanceTime(delay.minusMillis(1));
        synchronizer.handlePulse(buildPulse(1, 5));
        assertEquals(requestCountBefore, controllerHttp.getRequestCount(), "loaded before " + delay);

        advanceTime(Duration.ofMillis(1));
        synchronizer.handlePulse(buildPulse(1, 5));
        assertEquals(requestCountBefore + 1, controllerHttp.getRequestCount(), "did not load after " + delay);
    }

    // The interruption jnats reports when the connection drops.
    private void disconnect() {
        natsConnection.setStatus(Connection.Status.RECONNECTING);
        synchronizer.stopAnsweringUntilNextPulseLoads();
    }

    // Holds the snapshot load of this pulse open while duringLoad runs on this thread.
    private void handlePulseDuringSlowLoad(StatePulse pulse, Runnable duringLoad) throws InterruptedException {
        SlowLoad load = new SlowLoad(new CountDownLatch(1), new CountDownLatch(1));
        slowLoad = load;
        Thread pulseThread = Thread.ofPlatform().start(() -> synchronizer.handlePulse(pulse));
        try {
            assertTrue(load.started().await(5, TimeUnit.SECONDS), "the pulse did not load");
            duringLoad.run();
        } finally {
            load.released().countDown();
            pulseThread.join();
            slowLoad = null;
        }
    }

    private static void waitUntilBlocked(Thread thread) {
        while (thread.getState() != Thread.State.BLOCKED) {
            Thread.onSpinWait();
        }
    }

    // The interrupt ends the wait at its first sleep, so the test does not wait the 3 seconds.
    private void waitUntilTheInterruptEndsTheWait(StateRevision stateRevision) {
        Thread.currentThread().interrupt();
        synchronizer.awaitAndRequireRevision(stateRevision);
        boolean interruptKept = Thread.interrupted();
        assertTrue(interruptKept, "the wait cleared the interrupt");
    }

    private void applyLater(StateBatch batch) {
        try {
            Thread.sleep(100);
        } catch (InterruptedException e) {
            return;
        }
        synchronizer.handleBatch(batch);
    }

    private String getControllerUrl() {
        return "http://" + controllerHttp.getHostName() + ":" + controllerHttp.getPort();
    }

    private static StatePulse buildPulse(long epoch, long revision) {
        return StatePulse.newBuilder()
                .setEpoch(epoch)
                .setRevision(revision)
                .setCopiesMayAnswer(true)
                .build();
    }

    private static StateServerMetrics buildMetrics(String serverId, int playerCount) {
        return StateServerMetrics.newBuilder()
                .setServerId(toUuidBytes(serverId))
                .setPlayerCount(playerCount)
                .build();
    }

    private static StateBatch.Builder createBatchBuilder(long epoch, long baseRevision, long revision) {
        return StateBatch.newBuilder()
                .setEpoch(epoch)
                .setBaseRevision(baseRevision)
                .setRevision(revision);
    }

    private static NetworkState buildSnapshot(long epoch, long revision, String... serverIds) {
        NetworkState.Builder snapshot = NetworkState.newBuilder()
                .setEpoch(epoch)
                .setRevision(revision);
        for (String serverId : serverIds) {
            snapshot.addServers(buildStateServer(serverId));
        }
        return snapshot.build();
    }

    private static StateServerGroup buildUnreadableStateServerGroup() {
        return StateServerGroup.newBuilder()
                .setId(toUuidBytes("0a000000-0000-4000-8000-000000000301"))
                .setSummaryJson(ByteString.copyFromUtf8("{not json"))
                .build();
    }

    private static StateServer buildStateServer(String id) {
        return StateServer.newBuilder()
                .setId(toUuidBytes(id))
                .setNumericalId(1)
                .setState("AVAILABLE")
                .setPropertiesJson(ByteString.copyFromUtf8("{}"))
                .build();
    }

    private static ByteString toUuidBytes(String id) {
        UUID uuid = UUID.fromString(id);
        ByteBuffer bytes = ByteBuffer.allocate(16);
        bytes.putLong(uuid.getMostSignificantBits());
        bytes.putLong(uuid.getLeastSignificantBits());
        return ByteString.copyFrom(bytes.array());
    }

    private void advanceTime(Duration duration) {
        nanoTime.addAndGet(duration.toNanos());
    }
}
