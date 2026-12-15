package app.simplecloud.api.internal.networkcopy;

import app.simplecloud.api.internal.nats.FakeNatsConnection;
import app.simplecloud.api.server.Server;
import build.buf.gen.simplecloud.controller.v2.NetworkState;
import build.buf.gen.simplecloud.controller.v2.StateBatch;
import build.buf.gen.simplecloud.controller.v2.StateCopyMode;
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
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.io.IOException;
import java.time.Duration;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.Logger;
import java.util.random.RandomGenerator;

import static app.simplecloud.api.internal.networkcopy.StateMessages.toUuidBytes;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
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

    // Draws the middle of the range unless a test queued other draws, so by default the refresh comes after
    // 30 minutes.
    private static final class QueuedRandom implements RandomGenerator {
        private final Deque<Draw> queuedDraws = new ArrayDeque<>();
        private volatile @Nullable SlowLoad blockedDraw;

        @Override
        public long nextLong() {
            throw new UnsupportedOperationException("the synchronizer draws only from a range");
        }

        @Override
        public long nextLong(long bound) {
            return nextLong(0, bound);
        }

        @Override
        public long nextLong(long origin, long bound) {
            awaitReleaseIfBlocked();
            Draw draw = queuedDraws.isEmpty() ? Draw.MIDDLE : queuedDraws.poll();
            return switch (draw) {
                case LOWEST -> origin;
                case MIDDLE -> origin + (bound - origin) / 2;
                case HIGHEST -> bound - 1;
            };
        }

        private void awaitReleaseIfBlocked() {
            SlowLoad draw = blockedDraw;
            if (draw == null) {
                return;
            }
            blockedDraw = null;
            draw.started().countDown();
            try {
                draw.released().await(5, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
    }

    private static final String NETWORK_ID = "0d000000-0000-4000-8000-000000000001";
    private static final String FIRST_SERVER_ID = "00000000-0000-4000-8000-000000000201";
    private static final String SECOND_SERVER_ID = "00000000-0000-4000-8000-000000000202";

    private final TestClock clock = new TestClock();
    private final QueuedRandom random = new QueuedRandom();
    private MockWebServer controllerHttp;
    private volatile NetworkState servedSnapshot = buildSnapshot(1, 5, FIRST_SERVER_ID);
    private volatile int responseCode = 200;
    private volatile @Nullable SlowLoad slowLoad;
    private final FakeNatsConnection natsConnection = FakeNatsConnection.withoutRequests();
    private NetworkCopySynchronizer synchronizer;

    @BeforeEach
    void startControllerAndCreateSynchronizer() throws IOException {
        // Cross the nanoTime wraparound in the pulse and refresh tests.
        clock.advance(Duration.ofNanos(Long.MAX_VALUE).minusSeconds(10));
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
        synchronizer = new NetworkCopySynchronizer(new OkHttpClient(), getControllerUrl(), NETWORK_ID, "network-password", clock, random, NetworkCopySynchronizer.REVISION_WAIT_LIMIT);
        synchronizer.start(natsConnection.connection());
    }

    @AfterEach
    void stopController() throws IOException {
        controllerHttp.close();
    }

    @Test
    void readsGoToTheControllerUntilTheFirstPulseLoads() {
        assertNull(synchronizer.findReadableContents());

        synchronizer.handlePulse(buildPulse(1, 5));

        assertNotNull(synchronizer.findReadableContents().findServerById(FIRST_SERVER_ID));
    }

    @Test
    void firstPulseLoadsTheNetworkStateWithTheNetworkCredential() throws InterruptedException {
        synchronizer.handlePulse(buildPulse(1, 5));

        RecordedRequest loadRequest = controllerHttp.takeRequest();
        assertEquals("/v0/network-state", loadRequest.getPath());
        assertEquals(NETWORK_ID, loadRequest.getHeader("X-Network-ID"));
        assertEquals("network-password", loadRequest.getHeader("X-Network-Credential"));
        assertEquals("application/x-protobuf", loadRequest.getHeader("Accept"));
        assertEquals("start", loadRequest.getHeader("X-SC-State-Load-Reason"));
    }

    @Test
    void eachLoadAfterAPulseTellsTheControllerWhy() throws InterruptedException {
        synchronizer.handlePulse(buildPulse(1, 5));
        servedSnapshot = buildSnapshot(1, 6, FIRST_SERVER_ID);
        synchronizer.handlePulse(buildPulse(1, 6));
        synchronizer.handlePulse(buildPulse(1, 6));
        servedSnapshot = buildSnapshot(2, 6, FIRST_SERVER_ID);
        synchronizer.handlePulse(buildPulse(2, 6));
        synchronizer.onConnectionInterrupted();
        synchronizer.handlePulse(buildPulse(2, 6));
        clock.advance(Duration.ofMinutes(30));
        synchronizer.handlePulse(buildPulse(2, 6));

        assertEquals(List.of("start", "gap", "history", "interruption", "refresh"), takeLoadReasons());
    }

    @Test
    void loadAfterABatchDroppedTheCopyTellsTheControllerWhy() throws InterruptedException {
        synchronizer.handlePulse(buildPulse(1, 5));
        synchronizer.handleBatch(createBatchBuilder(1, 6, 7).build());
        synchronizer.handlePulse(buildPulse(1, 5));
        synchronizer.handlePulse(buildPulse(1, 5));
        synchronizer.handleBatch(createBatchBuilder(2, 1, 2).build());
        synchronizer.handlePulse(buildPulse(1, 5));
        synchronizer.handlePulse(buildPulse(1, 5));
        synchronizer.handleBatch(createBatchBuilder(1, 5, 6).addServerGroups(buildUnreadableStateServerGroup()).build());
        synchronizer.handlePulse(buildPulse(1, 5));

        assertEquals(List.of("start", "gap", "history", "unreadable"), takeLoadReasons());
    }

    @Test
    void copiesThatTheNextPulseDropsAgainMakeTheLoadsWaitLongerEachTime() throws InterruptedException {
        servedSnapshot = buildSnapshot(2, 5, FIRST_SERVER_ID);
        synchronizer.handlePulse(buildPulse(1, 5));
        synchronizer.handlePulse(buildPulse(1, 5));
        synchronizer.handlePulse(buildPulse(1, 5));
        clock.advance(Duration.ofSeconds(5).minusNanos(1));
        synchronizer.handlePulse(buildPulse(1, 5));
        int loadsBeforeTheFirstDelayEnds = takeLoadReasons().size();
        clock.advance(Duration.ofNanos(1));
        synchronizer.handlePulse(buildPulse(1, 5));
        synchronizer.handlePulse(buildPulse(1, 5));
        clock.advance(Duration.ofSeconds(10).minusNanos(1));
        synchronizer.handlePulse(buildPulse(1, 5));
        int loadsBeforeTheSecondDelayEnds = takeLoadReasons().size();
        clock.advance(Duration.ofNanos(1));
        synchronizer.handlePulse(buildPulse(1, 5));

        assertEquals(2, loadsBeforeTheFirstDelayEnds);
        assertEquals(1, loadsBeforeTheSecondDelayEnds);
        assertEquals(List.of("history"), takeLoadReasons());
    }

    @Test
    void retryOfAFailedLoadKeepsItsReason() throws InterruptedException {
        synchronizer.handlePulse(buildPulse(1, 5));
        responseCode = 500;
        synchronizer.handlePulse(buildPulse(1, 6));
        responseCode = 200;
        servedSnapshot = buildSnapshot(1, 6, FIRST_SERVER_ID);

        clock.advance(Duration.ofSeconds(5));
        synchronizer.handlePulse(buildPulse(1, 6));

        assertEquals(List.of("start", "gap", "gap"), takeLoadReasons());
        assertNotNull(synchronizer.findReadableContents());
    }

    @Test
    void overlappingReadsKeepTheirOwnRevisionEvenAfterSwitchingOff() throws Exception {
        synchronizer.handlePulse(buildPulse(1, 5));
        assertEquals(ReadMode.LOCAL, synchronizer.prepareRead());

        synchronizer.handleBatch(createBatchBuilder(1, 5, 6).build());
        FutureTask<Long> secondRead = new FutureTask<>(() -> {
            assertEquals(ReadMode.LOCAL, synchronizer.prepareRead());
            return synchronizer.takeSelectedCopy().revision();
        });
        Thread.ofPlatform().start(secondRead);
        assertEquals(6L, secondRead.get(5, TimeUnit.SECONDS));

        StatePulse off = buildPulse(1, 6).toBuilder()
                .setCopyMode(StateCopyMode.STATE_COPY_MODE_OFF)
                .build();
        synchronizer.handlePulse(off);

        assertEquals(5, synchronizer.takeSelectedCopy().revision());
        assertThrows(IllegalStateException.class, synchronizer::takeSelectedCopy);
        assertEquals(ReadMode.HTTP, synchronizer.prepareRead());
    }

    @Test
    void copiesTurnedOffAndOnAgainLoadAsOnAStart() throws InterruptedException {
        synchronizer.handlePulse(buildPulse(1, 5));
        synchronizer.handleBatch(createBatchBuilder(1, 6, 7).build());
        StatePulse copiesOffPulse = buildPulse(1, 5).toBuilder()
                .setCopyMode(StateCopyMode.STATE_COPY_MODE_OFF)
                .build();
        synchronizer.handlePulse(copiesOffPulse);

        synchronizer.handlePulse(buildPulse(1, 5));

        assertEquals(List.of("start", "start"), takeLoadReasons());
    }

    @Test
    void copiesTurnedOnAgainPauseBeforeTheirLoad() {
        synchronizer.handlePulse(buildPulse(1, 5));
        StatePulse copiesOffPulse = buildPulse(1, 5).toBuilder()
                .setCopyMode(StateCopyMode.STATE_COPY_MODE_OFF)
                .build();
        synchronizer.handlePulse(copiesOffPulse);

        synchronizer.handlePulse(buildPulse(1, 5));

        assertEquals(1, clock.pauses.size());
    }

    @Test
    void pulseAtTheCopysRevisionOnlyTakesItsMetrics() {
        synchronizer.handlePulse(buildPulse(1, 5));
        StatePulse pulseWithMetrics = buildPulse(1, 5).toBuilder()
                .addMetrics(buildMetrics(FIRST_SERVER_ID, 6))
                .build();

        synchronizer.handlePulse(pulseWithMetrics);

        assertEquals(1, controllerHttp.getRequestCount());
        Server server = synchronizer.findReadableContents().findServerById(FIRST_SERVER_ID);
        assertEquals(6, server.getPlayerCount());
    }

    @Test
    void pulseWithANewerRevisionLoads() {
        synchronizer.handlePulse(buildPulse(1, 5));
        servedSnapshot = buildSnapshot(1, 6, FIRST_SERVER_ID, SECOND_SERVER_ID);

        synchronizer.handlePulse(buildPulse(1, 6));

        assertEquals(2, controllerHttp.getRequestCount());
        assertNotNull(synchronizer.findReadableContents().findServerById(SECOND_SERVER_ID));
    }

    @Test
    void pulseWithAnotherHistoryIdLoads() {
        synchronizer.handlePulse(buildPulse(1, 5));
        servedSnapshot = buildSnapshot(2, 5, SECOND_SERVER_ID);

        synchronizer.handlePulse(buildPulse(2, 5));

        assertEquals(2, controllerHttp.getRequestCount());
        assertEquals(2, synchronizer.findReadableContents().historyId());
    }

    @Test
    void pulseOfAnotherHistoryIdWithALowerRevisionLoads() {
        synchronizer.handlePulse(buildPulse(1, 5));
        servedSnapshot = buildSnapshot(2, 3, SECOND_SERVER_ID);

        synchronizer.handlePulse(buildPulse(2, 3));

        assertEquals(2, controllerHttp.getRequestCount());
        assertNull(synchronizer.findReadableContents().findServerById(FIRST_SERVER_ID));
    }

    @Test
    void pulseAtTheCopysRevisionLoadsAgainOnceTheDrawnRefreshIntervalIsOver() {
        synchronizer.handlePulse(buildPulse(1, 5));

        clock.advance(Duration.ofMinutes(30).minusMillis(1));
        synchronizer.handlePulse(buildPulse(1, 5));
        assertEquals(1, controllerHttp.getRequestCount());

        clock.advance(Duration.ofMillis(1));
        synchronizer.handlePulse(buildPulse(1, 5));
        assertEquals(2, controllerHttp.getRequestCount());
    }

    @Test
    void eachLoadDrawsTheTimeToItsRefreshBetween25And35Minutes() {
        random.queuedDraws.add(Draw.LOWEST);
        random.queuedDraws.add(Draw.HIGHEST);
        synchronizer.handlePulse(buildPulse(1, 5));

        assertLoadsAgainOnlyAfter(Duration.ofMinutes(25));
        assertLoadsAgainOnlyAfter(Duration.ofMinutes(35));
    }

    @Test
    void onlyLoadsAfterALostCopyPauseFirst() {
        synchronizer.handlePulse(buildPulse(1, 5));
        servedSnapshot = buildSnapshot(1, 6, FIRST_SERVER_ID);
        synchronizer.handlePulse(buildPulse(1, 6));
        synchronizer.handlePulse(buildPulse(1, 6));
        servedSnapshot = buildSnapshot(2, 6, FIRST_SERVER_ID);
        synchronizer.handlePulse(buildPulse(2, 6));
        synchronizer.onConnectionInterrupted();
        synchronizer.handlePulse(buildPulse(2, 6));
        clock.advance(Duration.ofMinutes(30));
        synchronizer.handlePulse(buildPulse(2, 6));

        assertEquals(5, controllerHttp.getRequestCount());
        assertEquals(3, clock.pauses.size());
    }

    @Test
    void pauseBeforeALoadIsDrawnBetweenNothingAndThreeSeconds() {
        synchronizer.handlePulse(buildPulse(1, 5));
        servedSnapshot = buildSnapshot(1, 6, FIRST_SERVER_ID);
        random.queuedDraws.add(Draw.LOWEST);
        synchronizer.handlePulse(buildPulse(1, 6));
        synchronizer.handlePulse(buildPulse(1, 6));
        servedSnapshot = buildSnapshot(1, 7, FIRST_SERVER_ID);
        random.queuedDraws.add(Draw.HIGHEST);
        synchronizer.handlePulse(buildPulse(1, 7));

        assertEquals(List.of(Duration.ZERO, Duration.ofSeconds(3).minusNanos(1)), clock.pauses);
    }

    @Test
    void interruptDuringTheLoadPauseFailsTheLoadAndKeepsTheInterrupt() {
        synchronizer.handlePulse(buildPulse(1, 5));
        clock.interruptSleep = true;

        synchronizer.handlePulse(buildPulse(1, 6));

        boolean interruptKept = Thread.interrupted();
        assertTrue(interruptKept, "the load cleared the interrupt");
        assertEquals(1, controllerHttp.getRequestCount());
        assertNull(synchronizer.findReadableContents());
        clock.interruptSleep = false;
        assertLoadsAgainOnlyAfter(Duration.ofSeconds(5));
    }

    @Test
    void pulseWithTheCopysChecksumKeepsTheCopyAnswering() {
        synchronizer.handlePulse(buildPulse(1, 5));

        synchronizer.handlePulse(buildPulseWithChecksum(1, 5, contentHashOf(FIRST_SERVER_ID)));

        assertEquals(1, controllerHttp.getRequestCount());
        assertNotNull(synchronizer.findReadableContents());
    }

    @Test
    void pulseWithAnotherChecksumAtTheCopysRevisionDropsTheCopyAndLoadsAtOnce() throws InterruptedException {
        synchronizer.handlePulse(buildPulse(1, 5));
        servedSnapshot = buildSnapshot(1, 5, FIRST_SERVER_ID, SECOND_SERVER_ID);
        long controllerChecksum = contentHashOf(FIRST_SERVER_ID) ^ contentHashOf(SECOND_SERVER_ID);

        synchronizer.handlePulse(buildPulseWithChecksum(1, 5, controllerChecksum));

        assertEquals(List.of("start", "checksum"), takeLoadReasons());
        assertNotNull(synchronizer.findReadableContents().findServerById(SECOND_SERVER_ID));
    }

    @Test
    void repeatedChecksumMismatchesUseTheNormalRecoveryDelay() throws InterruptedException {
        synchronizer.handlePulse(buildPulse(1, 5));
        StatePulse mismatch = buildPulseWithChecksum(1, 5, ~contentHashOf(FIRST_SERVER_ID));
        synchronizer.handlePulse(mismatch);
        assertEquals(List.of("start", "checksum"), takeLoadReasons());

        for (int seconds : List.of(5, 10)) {
            synchronizer.handlePulse(mismatch);
            assertNull(synchronizer.findReadableContents());
            clock.advance(Duration.ofSeconds(seconds).minusMillis(1));
            synchronizer.handlePulse(mismatch);
            assertEquals(List.of(), takeLoadReasons());

            clock.advance(Duration.ofMillis(1));
            synchronizer.handlePulse(mismatch);
            assertEquals(List.of("checksum"), takeLoadReasons());
        }

        synchronizer.handlePulse(buildPulseWithChecksum(1, 5, contentHashOf(FIRST_SERVER_ID)));
        synchronizer.handlePulse(mismatch);
        assertEquals(List.of("checksum"), takeLoadReasons());
    }

    @Test
    void pulseBehindTheCopyTakesOnlyItsMetricsWhateverItsChecksum() {
        servedSnapshot = buildSnapshot(1, 6, FIRST_SERVER_ID);
        synchronizer.handlePulse(buildPulse(1, 5));
        StatePulse pulseWithMetrics = buildPulseWithChecksum(1, 5, 1).toBuilder()
                .addMetrics(buildMetrics(FIRST_SERVER_ID, 6))
                .build();

        synchronizer.handlePulse(pulseWithMetrics);

        assertEquals(1, controllerHttp.getRequestCount());
        Server server = synchronizer.findReadableContents().findServerById(FIRST_SERVER_ID);
        assertEquals(6, server.getPlayerCount());
    }

    @Test
    void pulseBehindTheCopyDoesNotLoadAgainOnceTheRefreshIntervalIsOver() {
        servedSnapshot = buildSnapshot(1, 6, FIRST_SERVER_ID);
        synchronizer.handlePulse(buildPulse(1, 5));

        clock.advance(Duration.ofMinutes(35));
        synchronizer.handlePulse(buildPulse(1, 5));

        assertEquals(1, controllerHttp.getRequestCount());
    }

    @Test
    void batchThatFitsIsApplied() {
        synchronizer.handlePulse(buildPulse(1, 5));
        StateBatch fittingBatch = createBatchBuilder(1, 5, 6)
                .addServers(buildStateServer(SECOND_SERVER_ID))
                .build();

        synchronizer.handleBatch(fittingBatch);

        assertEquals(6, synchronizer.findReadableContents().revision());
        assertNotNull(synchronizer.findReadableContents().findServerById(SECOND_SERVER_ID));
    }

    @Test
    void batchThatStartsAfterTheCopyMakesItForgetItselfUntilTheNextPulseLoads() {
        synchronizer.handlePulse(buildPulse(1, 5));

        synchronizer.handleBatch(createBatchBuilder(1, 6, 7).build());
        assertNull(synchronizer.findReadableContents());

        synchronizer.handlePulse(buildPulse(1, 5));
        assertEquals(2, controllerHttp.getRequestCount());
        assertNotNull(synchronizer.findReadableContents());
    }

    @Test
    void batchThatCannotBeReadMakesTheCopyForgetItselfUntilTheNextPulseLoads() {
        synchronizer.handlePulse(buildPulse(1, 5));
        StateBatch unreadableBatch = createBatchBuilder(1, 5, 6)
                .addServerGroups(buildUnreadableStateServerGroup())
                .build();

        synchronizer.handleBatch(unreadableBatch);
        assertNull(synchronizer.findReadableContents());

        synchronizer.handlePulse(buildPulse(1, 5));
        assertEquals(2, controllerHttp.getRequestCount());
        assertNotNull(synchronizer.findReadableContents());
    }

    @Test
    void batchOfAnotherHistoryIdMakesTheCopyForgetItself() {
        synchronizer.handlePulse(buildPulse(1, 5));

        synchronizer.handleBatch(createBatchBuilder(2, 3, 4).build());

        assertNull(synchronizer.findReadableContents());
    }

    @Test
    void batchTheCopyAlreadyHoldsIsIgnored() {
        synchronizer.handlePulse(buildPulse(1, 5));
        StateBatch alreadyAppliedBatch = createBatchBuilder(1, 3, 5)
                .addDeletedServerIds(toUuidBytes(FIRST_SERVER_ID))
                .build();

        synchronizer.handleBatch(alreadyAppliedBatch);

        assertNotNull(synchronizer.findReadableContents().findServerById(FIRST_SERVER_ID));
    }

    @Test
    void readsGoToTheControllerOnceNoPulseCameFor15Seconds() {
        synchronizer.handlePulse(buildPulse(1, 5));

        clock.advance(Duration.ofSeconds(15));
        assertNotNull(synchronizer.findReadableContents());

        clock.advance(Duration.ofMillis(1));
        assertNull(synchronizer.findReadableContents());

        synchronizer.handlePulse(buildPulse(1, 5));
        assertNotNull(synchronizer.findReadableContents());
    }

    @ParameterizedTest
    @EnumSource(names = {"STATE_COPY_MODE_OFF", "STATE_COPY_MODE_UNSPECIFIED"})
    void pulseWithCopiesOffForgetsTheCopyAndDoesNotLoad(StateCopyMode copyMode) {
        synchronizer.handlePulse(buildPulse(1, 5));
        StatePulse copiesOffPulse = buildPulse(1, 5).toBuilder()
                .setCopyMode(copyMode)
                .build();

        synchronizer.handlePulse(copiesOffPulse);
        synchronizer.handlePulse(copiesOffPulse);

        assertNull(synchronizer.findReadableContents());
        assertEquals(1, controllerHttp.getRequestCount());
    }

    @Test
    void pulseInSyncModeLoadsAndAppliesBatchesWithoutAnswering() {
        synchronizer.handlePulse(buildSyncPulse(1, 5));
        assertNull(synchronizer.findReadableContents());

        synchronizer.handleBatch(createBatchBuilder(1, 5, 6).addServers(buildStateServer(SECOND_SERVER_ID)).build());
        synchronizer.handlePulse(buildSyncPulse(1, 6));
        assertNull(synchronizer.findReadableContents());

        synchronizer.handlePulse(buildPulse(1, 6));
        assertEquals(1, controllerHttp.getRequestCount());
        assertNotNull(synchronizer.findReadableContents().findServerById(SECOND_SERVER_ID));
    }

    @Test
    void pulseInSyncModeStopsAnswersOfACopyThatAnswered() {
        synchronizer.handlePulse(buildPulse(1, 5));

        synchronizer.handlePulse(buildSyncPulse(1, 5));

        assertNull(synchronizer.findReadableContents());
    }

    @Test
    void waitForARevisionReturnsAtOnceInSyncMode() {
        synchronizer.handlePulse(buildSyncPulse(1, 5));

        assertTimeout(Duration.ofSeconds(1), () -> synchronizer.awaitEventRevision(new StateRevision(1, 6)));
    }

    @Test
    void snapshotThatCannotBeReadIsForgottenAndLoadedAgainFiveSecondsLater() {
        servedSnapshot = buildSnapshot(1, 5, FIRST_SERVER_ID).toBuilder()
                .addServerGroups(buildUnreadableStateServerGroup())
                .build();

        synchronizer.handlePulse(buildPulse(1, 5));
        assertNull(synchronizer.findReadableContents());

        servedSnapshot = buildSnapshot(1, 5, FIRST_SERVER_ID);
        clock.advance(Duration.ofSeconds(5));
        synchronizer.handlePulse(buildPulse(1, 5));
        assertNotNull(synchronizer.findReadableContents());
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
        clock.advance(Duration.ofSeconds(5));
        responseCode = 200;
        synchronizer.handlePulse(buildPulse(1, 5));
        assertNotNull(synchronizer.findReadableContents());

        responseCode = 500;
        synchronizer.handlePulse(buildPulse(1, 6));

        assertEquals(3, controllerHttp.getRequestCount());
        assertLoadsAgainOnlyAfter(Duration.ofSeconds(5));
    }

    @Test
    void failedRefreshKeepsTheCopyAnswering() {
        synchronizer.handlePulse(buildPulse(1, 5));
        clock.advance(Duration.ofMinutes(30));
        responseCode = 500;

        synchronizer.handlePulse(buildPulse(1, 5));

        assertEquals(2, controllerHttp.getRequestCount());
        assertNotNull(synchronizer.findReadableContents());
    }

    @Test
    void refreshSnapshotWhoseContentsCannotBeBuiltKeepsTheCopyAsItWas() {
        synchronizer.handlePulse(buildPulse(1, 5));
        clock.advance(Duration.ofMinutes(30));
        StateServer serverInAnUnknownState = buildStateServer(SECOND_SERVER_ID).toBuilder()
                .setState("HIBERNATING")
                .build();
        servedSnapshot = buildSnapshot(1, 5, FIRST_SERVER_ID).toBuilder()
                .addServers(serverInAnUnknownState)
                .build();

        synchronizer.handlePulse(buildPulse(1, 5));
        synchronizer.handleBatch(createBatchBuilder(1, 5, 6).build());

        assertEquals(2, controllerHttp.getRequestCount());
        assertEquals(6, synchronizer.findReadableContents().revision());
    }

    @Test
    void pulseAfterAFailedRefreshStillUpdatesMetrics() {
        synchronizer.handlePulse(buildPulse(1, 5));
        clock.advance(Duration.ofMinutes(30));
        responseCode = 500;
        synchronizer.handlePulse(buildPulse(1, 5));
        StatePulse pulseWithMetrics = buildPulse(1, 5).toBuilder()
                .addMetrics(buildMetrics(FIRST_SERVER_ID, 6))
                .build();
        clock.advance(Duration.ofSeconds(1));

        synchronizer.handlePulse(pulseWithMetrics);

        assertEquals(2, controllerHttp.getRequestCount());
        Server server = synchronizer.findReadableContents().findServerById(FIRST_SERVER_ID);
        assertEquals(6, server.getPlayerCount());
    }

    @Test
    void failedRefreshWaitsForTheNextRegularRefresh() throws InterruptedException {
        synchronizer.handlePulse(buildPulse(1, 5));
        clock.advance(Duration.ofMinutes(30));
        responseCode = 500;
        synchronizer.handlePulse(buildPulse(1, 5));
        responseCode = 200;

        assertLoadsAgainOnlyAfter(Duration.ofMinutes(30));

        assertEquals(List.of("start", "refresh", "refresh"), takeLoadReasons());
        assertNotNull(synchronizer.findReadableContents());
    }

    @Test
    void failedRefreshDoesNotDelayRecoveryAfterAReconnect() throws InterruptedException {
        synchronizer.handlePulse(buildPulse(1, 5));
        clock.advance(Duration.ofMinutes(30));
        responseCode = 500;
        synchronizer.handlePulse(buildPulse(1, 5));
        responseCode = 200;
        disconnect();
        natsConnection.setStatus(Connection.Status.CONNECTED);
        synchronizer.onConnectionInterrupted();

        synchronizer.handlePulse(buildPulse(1, 5));

        assertEquals(List.of("start", "refresh", "interruption"), takeLoadReasons());
        assertNotNull(synchronizer.findReadableContents());
    }

    @Test
    void failedLoadForAPulseAheadOfTheCopyStopsAnswersAndIsTriedAgainAfterFiveSeconds() {
        synchronizer.handlePulse(buildPulse(1, 5));
        responseCode = 500;

        synchronizer.handlePulse(buildPulse(1, 6));
        assertNull(synchronizer.findReadableContents());

        assertLoadsAgainOnlyAfter(Duration.ofSeconds(5));
    }

    @Test
    void refusedLoadIsNeverTriedAgain() {
        responseCode = 403;

        synchronizer.handlePulse(buildPulse(1, 5));
        synchronizer.handlePulse(buildPulse(1, 5));

        assertNull(synchronizer.findReadableContents());
        assertEquals(1, controllerHttp.getRequestCount());
    }

    @Test
    void networkIdThatIsNoUuidNeverSubscribes() {
        FakeNatsConnection nonUuidSynchronizerNatsConnection = FakeNatsConnection.withoutRequests();
        NetworkCopySynchronizer synchronizerWithNonUuidId = new NetworkCopySynchronizer(new OkHttpClient(), getControllerUrl(), "lobby-network", "", clock, random, NetworkCopySynchronizer.REVISION_WAIT_LIMIT);

        synchronizerWithNonUuidId.start(nonUuidSynchronizerNatsConnection.connection());

        assertEquals(Set.of(), nonUuidSynchronizerNatsConnection.subscribedSubjects());
    }

    @Test
    void pulseOnTheLowerCaseSubjectReachesASynchronizerOfAnUpperCaseNetworkId() throws InterruptedException {
        FakeNatsConnection upperCaseSynchronizerNatsConnection = FakeNatsConnection.withoutRequests();
        NetworkCopySynchronizer upperCaseSynchronizer = new NetworkCopySynchronizer(new OkHttpClient(), getControllerUrl(), NETWORK_ID.toUpperCase(), "", clock, random, NetworkCopySynchronizer.REVISION_WAIT_LIMIT);
        upperCaseSynchronizer.start(upperCaseSynchronizerNatsConnection.connection());
        String subject = NETWORK_ID + ".state.v1.pulse";
        byte[] pulseBytes = buildPulse(1, 5).toByteArray();
        NatsMessage pulseMessage = NatsMessage.builder()
                .subject(subject)
                .data(pulseBytes)
                .build();

        upperCaseSynchronizerNatsConnection.deliver(subject, pulseMessage);

        assertNotNull(upperCaseSynchronizer.findReadableContents());
    }

    @Test
    void serversOfACopyOfAnUpperCaseNetworkIdShowTheLowerCaseId() {
        NetworkCopySynchronizer upperCaseSynchronizer = new NetworkCopySynchronizer(new OkHttpClient(), getControllerUrl(), NETWORK_ID.toUpperCase(), "", clock, random, NetworkCopySynchronizer.REVISION_WAIT_LIMIT);
        upperCaseSynchronizer.start(FakeNatsConnection.withoutRequests().connection());

        upperCaseSynchronizer.handlePulse(buildPulse(1, 5));

        NetworkContents contents = upperCaseSynchronizer.findReadableContents();
        Server summary = contents.findServerById(FIRST_SERVER_ID);
        assertEquals(NETWORK_ID, summary.getNetworkId());
    }

    @Test
    void waitForARevisionReturnsOnceABatchBringsIt() throws InterruptedException {
        synchronizer.handlePulse(buildPulse(1, 5));
        StateBatch writeBatch = createBatchBuilder(1, 5, 6)
                .addServers(buildStateServer(SECOND_SERVER_ID))
                .build();
        Thread waiter = Thread.ofPlatform().start(() -> synchronizer.awaitEventRevision(new StateRevision(1, 6)));

        awaitThreadState(waiter, Thread.State.TIMED_WAITING);
        assertEquals(5, synchronizer.findReadableContents().revision());
        synchronizer.handleBatch(writeBatch);

        assertTimeout(Duration.ofSeconds(2), () -> waiter.join());
        assertEquals(6, synchronizer.findReadableContents().revision());
    }

    @Test
    void revisionWaitRechecksTheConnectionWhenAnEarlierBatchArrives() throws InterruptedException {
        synchronizer.handlePulse(buildPulse(1, 5));
        Thread waiter = Thread.ofPlatform().start(() -> synchronizer.awaitEventRevision(new StateRevision(1, 7)));
        awaitThreadState(waiter, Thread.State.TIMED_WAITING);

        natsConnection.setStatus(Connection.Status.RECONNECTING);
        synchronizer.handleBatch(createBatchBuilder(1, 5, 6).build());

        assertTrue(waiter.join(Duration.ofSeconds(1)), "still waiting for revision 7 while disconnected");
        natsConnection.setStatus(Connection.Status.CONNECTED);
        assertNull(synchronizer.findReadableContents());
        synchronizer.handleBatch(createBatchBuilder(1, 6, 7).build());
        assertEquals(7, synchronizer.findReadableContents().revision());
    }

    @Test
    void waitForNoRevisionReturnsAtOnce() {
        synchronizer.handlePulse(buildPulse(1, 5));

        assertTimeout(Duration.ofSeconds(1), () -> synchronizer.awaitEventRevision(null));
    }

    @Test
    void waitForARevisionReturnsAtOnceWhileReadsGoToTheController() {
        StateRevision revision = new StateRevision(1, 6);

        assertTimeout(Duration.ofSeconds(1), () -> synchronizer.awaitEventRevision(revision));
    }

    @Test
    @Timeout(10)
    void waitThatGivesUpAtItsLimitStopsAnswersUntilTheCopyHoldsTheRevision() {
        Duration revisionWaitLimit = Duration.ofMillis(200);
        synchronizer = new NetworkCopySynchronizer(new OkHttpClient(), getControllerUrl(), NETWORK_ID, "", clock, random, revisionWaitLimit);
        synchronizer.start(FakeNatsConnection.withoutRequests().connection());
        synchronizer.handlePulse(buildPulse(1, 5));
        StateRevision missingRevision = new StateRevision(1, 6);
        Duration longestWait = revisionWaitLimit.plusSeconds(2);
        long startNanos = System.nanoTime();

        synchronizer.awaitEventRevision(missingRevision);

        Duration waited = Duration.ofNanos(System.nanoTime() - startNanos);
        assertTrue(waited.compareTo(revisionWaitLimit) >= 0, "waited " + waited);
        assertTrue(waited.compareTo(longestWait) <= 0, "waited " + waited);
        assertNull(synchronizer.findReadableContents());
        assertTimeout(Duration.ofSeconds(1), () -> synchronizer.awaitEventRevision(missingRevision));

        synchronizer.handleBatch(createBatchBuilder(1, 5, 6).build());
        assertEquals(6, synchronizer.findReadableContents().revision());
    }

    @Test
    void revisionOfAnotherHistoryIdCostsNoWaitAndStopsAnswersUntilALoadAfterIt() {
        synchronizer.handlePulse(buildPulse(1, 5));
        StateRevision revisionWrittenAfterTheFailover = new StateRevision(2, 3);

        assertTimeout(Duration.ofSeconds(1), () -> synchronizer.awaitEventRevision(revisionWrittenAfterTheFailover));
        assertNull(synchronizer.findReadableContents());

        servedSnapshot = buildSnapshot(2, 3, FIRST_SERVER_ID);
        synchronizer.handlePulse(buildPulse(2, 3));
        assertEquals(2, synchronizer.findReadableContents().historyId());
    }

    @Test
    void copyLoadedAfterARevisionWasRequiredAnswersAtALowerRevisionOfAnotherHistoryId() {
        synchronizer.handlePulse(buildPulse(1, 5));
        waitUntilTheInterruptEndsTheWait(new StateRevision(1, 9));
        servedSnapshot = buildSnapshot(2, 4, FIRST_SERVER_ID);

        synchronizer.handlePulse(buildPulse(2, 4));

        assertEquals(4, synchronizer.findReadableContents().revision());
    }

    @Test
    void copyLoadedBeforeARevisionOfAnotherHistoryIdWasRequiredDoesNotAnswer() {
        servedSnapshot = buildSnapshot(2, 5, FIRST_SERVER_ID);
        synchronizer.handlePulse(buildPulse(2, 5));

        synchronizer.awaitEventRevision(new StateRevision(1, 9));

        assertNull(synchronizer.findReadableContents());
    }

    @Test
    void requiredRevisionOfTheCopysHistoryIdDoesNotReplaceOneOfAnotherHistoryId() {
        servedSnapshot = buildSnapshot(2, 5, FIRST_SERVER_ID);
        synchronizer.handlePulse(buildPulse(2, 5));
        synchronizer.awaitEventRevision(new StateRevision(1, 9));

        synchronizer.awaitEventRevision(new StateRevision(2, 5));

        assertNull(synchronizer.findReadableContents());
    }

    @Test
    void batchThatCannotBeParsedDropsTheCopy() throws InterruptedException {
        synchronizer.handlePulse(buildPulse(1, 5));

        deliverUnparsable(NETWORK_ID + ".state.v1.batch");
        synchronizer.handlePulse(buildPulse(1, 5));

        assertEquals(List.of("start", "unreadable"), takeLoadReasons());
    }

    @Test
    void messagesThatCannotBeParsedAreReportedAtMostOnceAMinute() throws InterruptedException {
        synchronizer.handlePulse(buildPulse(1, 5));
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
        Logger synchronizerLogger = Logger.getLogger(NetworkCopySynchronizer.class.getName());
        synchronizerLogger.addHandler(warningCollector);
        try {
            deliverUnparsable(NETWORK_ID + ".state.v1.pulse");
            deliverUnparsable(NETWORK_ID + ".state.v1.batch");
            clock.advance(Duration.ofMinutes(1).minusNanos(1));
            deliverUnparsable(NETWORK_ID + ".state.v1.pulse");
            int warningsWithinAMinute = warnings.size();
            clock.advance(Duration.ofNanos(1));
            deliverUnparsable(NETWORK_ID + ".state.v1.batch");

            assertEquals(1, warningsWithinAMinute);
            assertEquals(2, warnings.size());
        } finally {
            synchronizerLogger.removeHandler(warningCollector);
        }
    }

    @Test
    @Timeout(10)
    void readDuringARefreshNeverAnswersWithoutARevisionLearnedBeforeIt() throws InterruptedException {
        synchronizer.handlePulse(buildPulse(1, 5));
        Duration refreshInterval = Duration.ofMinutes(30);
        clock.advance(refreshInterval.minusSeconds(10));
        synchronizer.handlePulse(buildPulse(1, 5));
        waitUntilTheInterruptEndsTheWait(new StateRevision(1, 6));
        clock.advance(Duration.ofSeconds(10));
        servedSnapshot = buildSnapshot(1, 6, FIRST_SERVER_ID);
        // The refresh interval is drawn after the load, before the loaded copy answers.
        SlowLoad draw = new SlowLoad(new CountDownLatch(1), new CountDownLatch(1));
        random.blockedDraw = draw;

        Thread pulseThread = Thread.ofPlatform().start(() -> synchronizer.handlePulse(buildPulse(1, 5)));
        assertTrue(draw.started().await(5, TimeUnit.SECONDS), "the pulse did not load");
        NetworkContents contentsDuringLoad = synchronizer.findReadableContents();
        draw.released().countDown();
        pulseThread.join();

        assertNull(contentsDuringLoad);
        assertEquals(List.of("start", "refresh"), takeLoadReasons());
        assertEquals(6, synchronizer.findReadableContents().revision());
    }

    @Test
    void lateRevisionOfThePreviousHistoryCostsNoWaitAndNoLoad() throws InterruptedException {
        synchronizer.handlePulse(buildPulse(1, 5));
        servedSnapshot = buildSnapshot(2, 5, FIRST_SERVER_ID);
        synchronizer.handlePulse(buildPulse(2, 5));

        assertTimeout(Duration.ofSeconds(1), () -> synchronizer.awaitEventRevision(new StateRevision(1, 9)));
        synchronizer.handlePulse(buildPulse(2, 5));

        assertEquals(List.of("start", "history"), takeLoadReasons());
        assertNotNull(synchronizer.findReadableContents());
    }

    @Test
    void aLateRevisionFromTwoSwitchoversAgoRequiresAFreshSnapshot() throws InterruptedException {
        synchronizer.handlePulse(buildPulse(1, 5));
        servedSnapshot = buildSnapshot(2, 5, FIRST_SERVER_ID);
        synchronizer.handlePulse(buildPulse(2, 5));
        synchronizer.handlePulse(buildPulse(2, 5));
        servedSnapshot = buildSnapshot(3, 5, FIRST_SERVER_ID);
        synchronizer.handlePulse(buildPulse(3, 5));
        synchronizer.handlePulse(buildPulse(3, 5));

        synchronizer.awaitEventRevision(new StateRevision(1, 9));
        assertNull(synchronizer.findReadableContents());
        synchronizer.handlePulse(buildPulse(3, 5));

        assertEquals(List.of("start", "history", "history", "history"), takeLoadReasons());
        assertEquals(3, synchronizer.findReadableContents().historyId());
    }

    @Test
    void writeWithoutARevisionKeepsTheCopySilentUntilTheNextPulseLoads() throws InterruptedException {
        synchronizer.handlePulse(buildPulse(1, 5));

        assertTimeout(Duration.ofSeconds(1), () -> synchronizer.awaitWriteRevision(null));
        NetworkContents contentsAfterWrite = synchronizer.findReadableContents();
        synchronizer.handlePulse(buildPulse(1, 5));

        assertNull(contentsAfterWrite);
        assertEquals(List.of("start", "no-revision"), takeLoadReasons());
        assertNotNull(synchronizer.findReadableContents());
    }

    @Test
    @Timeout(10)
    void writeWithoutARevisionDuringASnapshotNeedsOneMoreSnapshot() throws InterruptedException {
        synchronizer.handlePulse(buildPulse(1, 5));
        synchronizer.awaitWriteRevision(null);

        try (HeldSnapshot snapshot = new HeldSnapshot(buildPulse(1, 5))) {
            snapshot.awaitRequest();
            synchronizer.awaitWriteRevision(null);
        }

        assertNull(synchronizer.findReadableContents());
        synchronizer.handlePulse(buildPulse(1, 5));
        assertNotNull(synchronizer.findReadableContents());
        assertEquals(List.of("start", "no-revision", "no-revision"), takeLoadReasons());
    }

    @Test
    void metricsAndAnEarlierBatchCannotHideAMissingChange() {
        synchronizer.handlePulse(buildPulse(1, 5));
        waitUntilTheInterruptEndsTheWait(new StateRevision(1, 7));
        synchronizer.awaitEventRevision(new StateRevision(1, 6));

        synchronizer.handlePulse(buildPulse(1, 5));
        assertNull(synchronizer.findReadableContents());
        synchronizer.handleBatch(createBatchBuilder(1, 5, 6).build());
        assertNull(synchronizer.findReadableContents());

        synchronizer.handleBatch(createBatchBuilder(1, 6, 7).build());
        assertEquals(7, synchronizer.findReadableContents().revision());
        assertEquals(1, controllerHttp.getRequestCount());
    }

    @Test
    @Timeout(10)
    void conflictingHistoriesDuringOneRequestNeedAFreshSnapshot() throws InterruptedException {
        synchronizer.handlePulse(buildPulse(1, 5));
        servedSnapshot = buildSnapshot(2, 6, FIRST_SERVER_ID);

        try (HeldSnapshot snapshot = new HeldSnapshot(buildPulse(2, 6))) {
            snapshot.awaitRequest();
            synchronizer.awaitEventRevision(new StateRevision(1, 7));
            synchronizer.awaitEventRevision(new StateRevision(2, 6));
        }

        assertNull(synchronizer.findReadableContents());
        synchronizer.handlePulse(buildPulse(2, 6));
        assertNull(synchronizer.findReadableContents());
        clock.advance(Duration.ofSeconds(5));
        synchronizer.handlePulse(buildPulse(2, 6));
        assertEquals(2, synchronizer.findReadableContents().historyId());
        assertEquals(List.of("start", "history", "history"), takeLoadReasons());
    }

    @Test
    @Timeout(10)
    void failedRefreshKeepsChangesThatWereMissingBeforeItStarted() throws InterruptedException {
        synchronizer.handlePulse(buildPulse(1, 5));
        waitUntilTheInterruptEndsTheWait(new StateRevision(1, 7));
        clock.advance(Duration.ofMinutes(31));
        responseCode = 503;

        synchronizer.handlePulse(buildPulse(1, 5));

        assertEquals(List.of("start", "refresh"), takeLoadReasons());
        assertNull(synchronizer.findReadableContents());
        synchronizer.handleBatch(createBatchBuilder(1, 5, 7).build());
        assertEquals(7, synchronizer.findReadableContents().revision());
    }

    @Test
    void lateRevisionOfAHistoryIdNeverSeenCostsOneLoadAtTheNextPulse() throws InterruptedException {
        servedSnapshot = buildSnapshot(2, 5, FIRST_SERVER_ID);
        synchronizer.handlePulse(buildPulse(2, 5));
        synchronizer.awaitEventRevision(new StateRevision(1, 9));
        assertNull(synchronizer.findReadableContents());

        synchronizer.handlePulse(buildPulse(2, 5));
        synchronizer.handlePulse(buildPulse(2, 5));

        assertEquals(List.of("start", "history"), takeLoadReasons());
        assertNotNull(synchronizer.findReadableContents());
    }

    @Test
    @Timeout(10)
    void revisionToldDuringALoadStaysRequiredAfterIt() throws InterruptedException {
        synchronizer.handlePulse(buildPulse(1, 5));
        servedSnapshot = buildSnapshot(1, 6, FIRST_SERVER_ID);

        try (HeldSnapshot snapshot = new HeldSnapshot(buildPulse(1, 6))) {
            snapshot.awaitRequest();
            synchronizer.awaitEventRevision(new StateRevision(1, 7));
        }

        assertNull(synchronizer.findReadableContents());
        synchronizer.handleBatch(createBatchBuilder(1, 6, 7).build());
        assertEquals(7, synchronizer.findReadableContents().revision());
    }

    @Test
    void aLaterWriteRaisesTheRevisionNeededAfterAnEvent() {
        synchronizer.handlePulse(buildPulse(1, 5));
        waitUntilTheInterruptEndsTheWait(new StateRevision(1, 6));
        long higherUnsignedRevision = Long.MIN_VALUE;

        synchronizer.awaitWriteRevision(new StateRevision(1, higherUnsignedRevision));
        synchronizer.handleBatch(createBatchBuilder(1, 5, 6).build());
        assertNull(synchronizer.findReadableContents());

        synchronizer.handleBatch(createBatchBuilder(1, 6, higherUnsignedRevision).build());
        assertEquals(higherUnsignedRevision, synchronizer.findReadableContents().revision());
    }

    @Test
    void readsGoToTheControllerWhileTheConnectionIsDown() {
        synchronizer.handlePulse(buildPulse(1, 5));

        natsConnection.setStatus(Connection.Status.RECONNECTING);

        assertNull(synchronizer.findReadableContents());
    }

    @Test
    void loadDuringAnOutageDoesNotAnswerOnceTheConnectionIsBack() {
        synchronizer.handlePulse(buildPulse(1, 5));
        StatePulse pulseQueuedBeforeTheOutage = buildPulse(1, 5);
        disconnect();
        synchronizer.handlePulse(pulseQueuedBeforeTheOutage);
        assertEquals(2, controllerHttp.getRequestCount());

        natsConnection.setStatus(Connection.Status.CONNECTED);

        assertNull(synchronizer.findReadableContents());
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
        assertNotNull(synchronizer.findReadableContents().findServerById(SECOND_SERVER_ID));
    }

    @Test
    @Timeout(10)
    void loadBegunDuringAnOutageDoesNotAnswerWhenTheConnectionIsBackBeforeItEnds() throws InterruptedException {
        synchronizer.handlePulse(buildPulse(1, 5));
        StatePulse firstPulseQueuedBeforeTheOutage = buildPulse(1, 5);
        StatePulse secondPulseQueuedBeforeTheOutage = buildPulse(1, 5);
        disconnect();

        try (HeldSnapshot snapshot = new HeldSnapshot(firstPulseQueuedBeforeTheOutage)) {
            snapshot.awaitRequest();
            natsConnection.setStatus(Connection.Status.CONNECTED);
        }

        assertNull(synchronizer.findReadableContents());
        servedSnapshot = buildSnapshot(1, 6, FIRST_SERVER_ID, SECOND_SERVER_ID);
        synchronizer.handlePulse(secondPulseQueuedBeforeTheOutage);
        assertEquals(3, controllerHttp.getRequestCount());
        assertNotNull(synchronizer.findReadableContents().findServerById(SECOND_SERVER_ID));
    }

    @Test
    void interruptionStopsAnswersAtOnce() {
        synchronizer.handlePulse(buildPulse(1, 5));

        synchronizer.onConnectionInterrupted();

        assertNull(synchronizer.findReadableContents());
    }

    @Test
    void pulseAtTheCopysRevisionQueuedBeforeAnInterruptionLoadsTheChangeTheInterruptionLost() {
        synchronizer.handlePulse(buildPulse(1, 5));
        StatePulse pulseQueuedBeforeTheInterruption = buildPulse(1, 5);
        servedSnapshot = buildSnapshot(1, 6, FIRST_SERVER_ID, SECOND_SERVER_ID);
        synchronizer.onConnectionInterrupted();

        synchronizer.handlePulse(pulseQueuedBeforeTheInterruption);

        assertEquals(2, controllerHttp.getRequestCount());
        assertNotNull(synchronizer.findReadableContents().findServerById(SECOND_SERVER_ID));
    }

    @Test
    void pulseAfterTheReconnectLoadsAgainAfterALoadDuringTheInterruption() {
        synchronizer.handlePulse(buildPulse(1, 5));
        StatePulse firstQueuedPulse = buildPulse(1, 5);
        StatePulse secondQueuedPulse = buildPulse(1, 5);
        synchronizer.onConnectionInterrupted();
        synchronizer.handlePulse(firstQueuedPulse);
        servedSnapshot = buildSnapshot(1, 6, FIRST_SERVER_ID, SECOND_SERVER_ID);

        synchronizer.onConnectionInterrupted();
        synchronizer.handlePulse(secondQueuedPulse);

        assertEquals(3, controllerHttp.getRequestCount());
        assertNotNull(synchronizer.findReadableContents().findServerById(SECOND_SERVER_ID));
    }

    @Test
    @Timeout(10)
    void pulseThatWasLoadingWhenTheInterruptionCameDoesNotAnswerAgain() throws InterruptedException {
        synchronizer.handlePulse(buildPulse(1, 5));
        servedSnapshot = buildSnapshot(1, 6, FIRST_SERVER_ID);

        try (HeldSnapshot snapshot = new HeldSnapshot(buildPulse(1, 6))) {
            snapshot.awaitRequest();
            assertTimeoutPreemptively(Duration.ofSeconds(1), synchronizer::onConnectionInterrupted);
        }

        assertNull(synchronizer.findReadableContents());
        synchronizer.handlePulse(buildPulse(1, 6));
        assertEquals(6, synchronizer.findReadableContents().revision());
    }

    @Test
    @Timeout(10)
    void pulseThatWaitedForTheLockWhenTheInterruptionCameDoesNotAnswerAgain() throws InterruptedException {
        synchronizer.handlePulse(buildPulse(1, 5));
        servedSnapshot = buildSnapshot(1, 6, FIRST_SERVER_ID);
        Thread waitingPulseThread;

        try (HeldSnapshot snapshot = new HeldSnapshot(buildPulse(1, 6))) {
            snapshot.awaitRequest();
            waitingPulseThread = Thread.ofPlatform().start(() -> synchronizer.handlePulse(buildPulse(1, 6)));
            awaitThreadState(waitingPulseThread, Thread.State.BLOCKED);
            synchronizer.onConnectionInterrupted();
        }
        waitingPulseThread.join();

        assertNull(synchronizer.findReadableContents());
    }

    @Test
    @Timeout(10)
    void pulseAheadOfTheCopyStopsAnswersBeforeItsLoad() throws InterruptedException {
        synchronizer.handlePulse(buildPulse(1, 5));
        servedSnapshot = buildSnapshot(1, 6, FIRST_SERVER_ID);

        try (HeldSnapshot snapshot = new HeldSnapshot(buildPulse(1, 6))) {
            snapshot.awaitRequest();
            NetworkContents contents = assertTimeout(Duration.ofSeconds(1), synchronizer::findReadableContents);
            assertNull(contents);
        }

        assertEquals(6, synchronizer.findReadableContents().revision());
    }

    @Test
    @Timeout(10)
    void pulseOfAnotherHistoryIdStopsAnswersBeforeItsLoad() throws InterruptedException {
        synchronizer.handlePulse(buildPulse(1, 5));
        servedSnapshot = buildSnapshot(2, 5, FIRST_SERVER_ID);

        try (HeldSnapshot snapshot = new HeldSnapshot(buildPulse(2, 5))) {
            snapshot.awaitRequest();
            NetworkContents contents = assertTimeout(Duration.ofSeconds(1), synchronizer::findReadableContents);
            assertNull(contents);
        }

        assertEquals(2, synchronizer.findReadableContents().historyId());
    }

    @Test
    @Timeout(10)
    void refreshAfterTheDrawnIntervalKeepsAnsweringWhileItLoads() throws InterruptedException {
        advanceToRefreshWithAFreshCopy();

        try (HeldSnapshot snapshot = new HeldSnapshot(buildPulse(1, 5))) {
            snapshot.awaitRequest();
            NetworkContents contents = assertTimeout(Duration.ofSeconds(1), synchronizer::findReadableContents);
            assertNotNull(contents);
        }

        assertEquals(2, controllerHttp.getRequestCount());
    }

    @Test
    @Timeout(10)
    void switchToSyncStopsLocalReadsBeforeTheRefreshFinishes() throws InterruptedException {
        advanceToRefreshWithAFreshCopy();
        responseCode = 500;

        try (HeldSnapshot snapshot = new HeldSnapshot(buildSyncPulse(1, 5))) {
            snapshot.awaitRequest();
            NetworkContents contents = assertTimeout(Duration.ofSeconds(1), synchronizer::findReadableContents);
            assertNull(contents);
        }

        assertNull(synchronizer.findReadableContents());
        synchronizer.handlePulse(buildPulse(1, 5));
        assertNotNull(synchronizer.findReadableContents());
        assertEquals(2, controllerHttp.getRequestCount());
    }

    private void advanceToRefreshWithAFreshCopy() {
        synchronizer.handlePulse(buildPulse(1, 5));
        clock.advance(Duration.ofMinutes(30).minusSeconds(5));
        synchronizer.handlePulse(buildPulse(1, 5));
        clock.advance(Duration.ofSeconds(5));
    }

    @Test
    void closeReturnsNormallyWhenTheNatsConnectionIsAlreadyClosed() {
        natsConnection.close();

        assertDoesNotThrow(synchronizer::close);
    }

    @Test
    void aSynchronizerThatWasNeverStartedHasNoContents() {
        NetworkCopySynchronizer neverStarted = new NetworkCopySynchronizer(new OkHttpClient(), getControllerUrl(), NETWORK_ID, "");

        assertNull(neverStarted.findReadableContents());
    }

    // The reason header of each request since the last call, in order.
    private List<String> takeLoadReasons() throws InterruptedException {
        List<String> loadReasons = new ArrayList<>();
        RecordedRequest request = controllerHttp.takeRequest(0, TimeUnit.SECONDS);
        while (request != null) {
            loadReasons.add(request.getHeader("X-SC-State-Load-Reason"));
            request = controllerHttp.takeRequest(0, TimeUnit.SECONDS);
        }
        return loadReasons;
    }

    private void assertLoadsAgainOnlyAfter(Duration delay) {
        int requestCountBefore = controllerHttp.getRequestCount();
        clock.advance(delay.minusMillis(1));
        synchronizer.handlePulse(buildPulse(1, 5));
        assertEquals(requestCountBefore, controllerHttp.getRequestCount(), "loaded before " + delay);

        clock.advance(Duration.ofMillis(1));
        synchronizer.handlePulse(buildPulse(1, 5));
        assertEquals(requestCountBefore + 1, controllerHttp.getRequestCount(), "did not load after " + delay);
    }

    // The interruption jnats reports when the connection drops.
    private void disconnect() {
        natsConnection.setStatus(Connection.Status.RECONNECTING);
        synchronizer.onConnectionInterrupted();
    }

    private final class HeldSnapshot implements AutoCloseable {
        private final SlowLoad load = new SlowLoad(new CountDownLatch(1), new CountDownLatch(1));
        private final Thread pulseThread;

        HeldSnapshot(StatePulse pulse) {
            slowLoad = load;
            pulseThread = Thread.ofPlatform().start(() -> synchronizer.handlePulse(pulse));
        }

        void awaitRequest() throws InterruptedException {
            assertTrue(load.started().await(5, TimeUnit.SECONDS), "the pulse did not load");
        }

        @Override
        public void close() throws InterruptedException {
            load.released().countDown();
            pulseThread.join();
            slowLoad = null;
        }
    }

    private static void awaitThreadState(Thread thread, Thread.State expected) {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        Thread.State state = thread.getState();
        while (state != expected && state != Thread.State.TERMINATED && System.nanoTime() < deadline) {
            Thread.onSpinWait();
            state = thread.getState();
        }
        assertEquals(expected, state);
    }

    // Two bytes that start a field whose number is not valid in protobuf.
    private void deliverUnparsable(String subject) throws InterruptedException {
        byte[] unparsable = {(byte) 0xFF, (byte) 0xFF};
        natsConnection.deliver(subject, NatsMessage.builder().subject(subject).data(unparsable).build());
    }

    private void waitUntilTheInterruptEndsTheWait(StateRevision stateRevision) {
        Thread.currentThread().interrupt();
        synchronizer.awaitEventRevision(stateRevision);
        boolean interruptKept = Thread.interrupted();
        assertTrue(interruptKept, "the wait cleared the interrupt");
    }

    private String getControllerUrl() {
        return "http://" + controllerHttp.getHostName() + ":" + controllerHttp.getPort();
    }

    private static StatePulse buildPulse(long historyId, long revision) {
        return StatePulse.newBuilder()
                .setHistoryId(historyId)
                .setRevision(revision)
                .setCopyMode(StateCopyMode.STATE_COPY_MODE_ANSWER)
                .build();
    }

    private static StatePulse buildPulseWithChecksum(long historyId, long revision, long checksum) {
        return buildPulse(historyId, revision).toBuilder()
                .setChecksum(checksum)
                .build();
    }

    private static StatePulse buildSyncPulse(long historyId, long revision) {
        return buildPulse(historyId, revision).toBuilder()
                .setCopyMode(StateCopyMode.STATE_COPY_MODE_SYNC)
                .build();
    }

    private static StateServerMetrics buildMetrics(String serverId, int playerCount) {
        return StateServerMetrics.newBuilder()
                .setServerId(toUuidBytes(serverId))
                .setPlayerCount(playerCount)
                .build();
    }

    private static StateBatch.Builder createBatchBuilder(long historyId, long baseRevision, long revision) {
        return StateBatch.newBuilder()
                .setHistoryId(historyId)
                .setBaseRevision(baseRevision)
                .setRevision(revision);
    }

    private static NetworkState buildSnapshot(long historyId, long revision, String... serverIds) {
        NetworkState.Builder snapshot = NetworkState.newBuilder()
                .setHistoryId(historyId)
                .setRevision(revision);
        for (String serverId : serverIds) {
            snapshot.addServers(buildStateServer(serverId));
        }
        return snapshot.build();
    }

    private static StateServerGroup buildUnreadableStateServerGroup() {
        return StateServerGroup.newBuilder()
                .setId(toUuidBytes("0a000000-0000-4000-8000-000000000301"))
                .setSourceType("image")
                .setScalingJson(ByteString.copyFromUtf8("{not json"))
                .build();
    }

    private static StateServer buildStateServer(String id) {
        return StateServer.newBuilder()
                .setId(toUuidBytes(id))
                .setNumericalId(1)
                .setState("AVAILABLE")
                .setPropertiesJson(ByteString.copyFromUtf8("{}"))
                .setContentHash(contentHashOf(id))
                .build();
    }

    // Any number that differs between the test servers will do: the controller computes the real one.
    private static long contentHashOf(String serverId) {
        return UUID.fromString(serverId).getLeastSignificantBits();
    }
}
