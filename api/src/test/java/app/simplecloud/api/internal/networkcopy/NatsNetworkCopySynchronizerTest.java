package app.simplecloud.api.internal.networkcopy;

import app.simplecloud.api.internal.networkcopy.FakeStateController.LoadRequest;
import app.simplecloud.api.server.Server;
import app.simplecloud.api.server.ServerState;
import build.buf.gen.simplecloud.controller.v2.StatePulse;
import build.buf.gen.simplecloud.controller.v2.StateServer;
import io.nats.client.Connection;
import io.nats.client.ConnectionListener;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BooleanSupplier;

import static app.simplecloud.api.internal.networkcopy.FakeStateController.NETWORK_ID;
import static app.simplecloud.api.internal.networkcopy.TestStates.HISTORY;
import static app.simplecloud.api.internal.networkcopy.TestStates.OTHER_HISTORY;
import static app.simplecloud.api.internal.networkcopy.TestStates.batch;
import static app.simplecloud.api.internal.networkcopy.TestStates.metrics;
import static app.simplecloud.api.internal.networkcopy.TestStates.pulse;
import static app.simplecloud.api.internal.networkcopy.TestStates.server;
import static app.simplecloud.api.internal.networkcopy.TestStates.snapshot;
import static build.buf.gen.simplecloud.controller.v2.StateCopyMode.STATE_COPY_MODE_ANSWER;
import static build.buf.gen.simplecloud.controller.v2.StateCopyMode.STATE_COPY_MODE_OFF;
import static build.buf.gen.simplecloud.controller.v2.StateCopyMode.STATE_COPY_MODE_SYNC;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class NatsNetworkCopySynchronizerTest {

    private static final String SERVER_ID = TestStates.id(1);
    private static final Duration NO_LOAD_PERIOD = Duration.ofMillis(300);

    private final FakeStateController controller = new FakeStateController();
    private NatsNetworkCopySynchronizer synchronizer;

    @AfterEach
    void closeSynchronizer() {
        if (synchronizer != null) {
            synchronizer.close();
        }
    }

    @Test
    void answersFromTheFirstSnapshotWithoutWaitingForAPulse() throws Exception {
        controller.answerLoad(snapshot(STATE_COPY_MODE_ANSWER, 1).addServers(server(SERVER_ID)).build());
        synchronizer = controller.startSynchronizer(new TestTimings().build());

        synchronizer.awaitStartup().get(1, TimeUnit.SECONDS);

        assertEquals(LoadReason.START, controller.awaitLoad());
        assertTrue(synchronizer.isCopyAnswering());
        assertTrue(answeringCopy().findServer(SERVER_ID).isPresent());
    }

    @Test
    void loadsTheFirstSnapshotOnlyAfterTheBrokerConfirmedTheSubscriptions() throws Exception {
        controller.broker().stopAnsweringFlushes();
        controller.answerLoad(snapshot(STATE_COPY_MODE_ANSWER, 1).build());
        synchronizer = controller.startSynchronizer(new TestTimings().build());

        assertTrue(controller.broker().isSubscribed(NETWORK_ID + ".state.v1.batch"));
        assertTrue(controller.broker().isSubscribed(NETWORK_ID + ".state.v1.pulse"));
        controller.assertNoLoadWithin(NO_LOAD_PERIOD);
        controller.broker().answerFlushes();

        assertEquals(LoadReason.START, controller.awaitLoad());
    }

    @Test
    void aPulseBeforeTheConfirmationStartsTheFirstLoad() throws Exception {
        controller.broker().stopAnsweringFlushes();
        controller.answerLoad(snapshot(STATE_COPY_MODE_ANSWER, 1).build());
        synchronizer = controller.startSynchronizer(new TestTimings().build());

        controller.publishPulse(pulse(STATE_COPY_MODE_ANSWER, 1).build());

        assertEquals(LoadReason.START, controller.awaitLoad());
        synchronizer.awaitStartup().get(1, TimeUnit.SECONDS);
        assertTrue(synchronizer.isCopyAnswering());
    }

    @Test
    void aFirstPulseThatSaysCopiesAreOffStillLetsTheFirstLoadEndTheStartup() throws Exception {
        controller.broker().stopAnsweringFlushes();
        controller.answerLoadWithCopiesOff();
        synchronizer = controller.startSynchronizer(new TestTimings().build());

        controller.publishPulse(pulse(STATE_COPY_MODE_OFF, 1).build());

        assertEquals(LoadReason.START, controller.awaitLoad());
        synchronizer.awaitStartup().get(1, TimeUnit.SECONDS);
        assertFalse(synchronizer.isCopyAnswering());
    }

    @Test
    void firstReadsWaitNoLongerThanTheStartupWait() throws Exception {
        Duration startupWait = Duration.ofMillis(300);
        long startNanos = System.nanoTime();
        // The test never answers the load.
        synchronizer = controller.startSynchronizer(new TestTimings().startupWait(startupWait).build());

        synchronizer.awaitStartup().get(2, TimeUnit.SECONDS);

        assertTrue(System.nanoTime() - startNanos >= startupWait.toNanos());
        assertFalse(synchronizer.isCopyAnswering());
    }

    @Test
    void keepsNoCopyWhileCopiesAreOffAndLoadsOneWhenTheyAreSwitchedOn() throws Exception {
        controller.answerLoadWithCopiesOff();
        synchronizer = controller.startSynchronizer(new TestTimings().build());
        synchronizer.awaitStartup().get(1, TimeUnit.SECONDS);
        assertEquals(LoadReason.START, controller.awaitLoad());

        controller.publishPulse(pulse(STATE_COPY_MODE_OFF, 1).build());
        controller.publishPulse(pulse(STATE_COPY_MODE_OFF, 2).build());

        controller.assertNoLoadWithin(NO_LOAD_PERIOD);
        assertFalse(synchronizer.isCopyAnswering());

        controller.answerLoad(snapshot(STATE_COPY_MODE_ANSWER, 2).build());
        controller.publishPulse(pulse(STATE_COPY_MODE_ANSWER, 2).build());

        assertEquals(LoadReason.START, controller.awaitLoad());
        awaitCondition(synchronizer::isCopyAnswering);
    }

    @Test
    void aPulseThatSwitchesCopiesOffDropsTheCopy() throws Exception {
        startAnsweringAt(1);

        controller.publishPulse(pulse(STATE_COPY_MODE_OFF, 1).build());
        assertFalse(synchronizer.isCopyAnswering());
        controller.answerLoad(snapshot(STATE_COPY_MODE_ANSWER, 1).build());
        controller.publishPulse(pulse(STATE_COPY_MODE_ANSWER, 1).build());

        // Not a refresh: the copy is gone.
        assertEquals(LoadReason.START, controller.awaitLoad());
    }

    @Test
    void syncModeKeepsTheCopyInStepWhileReadsUseHttp() throws Exception {
        controller.answerLoad(snapshot(STATE_COPY_MODE_SYNC, 1)
                .addServers(server(SERVER_ID).setState("STARTING"))
                .build());
        synchronizer = controller.startSynchronizer(new TestTimings().build());
        synchronizer.awaitStartup().get(1, TimeUnit.SECONDS);
        assertEquals(LoadReason.START, controller.awaitLoad());
        assertFalse(synchronizer.isCopyAnswering());

        controller.publishBatch(batch(1, 2).addServers(server(SERVER_ID).setState("AVAILABLE")).build());
        controller.publishPulse(pulse(STATE_COPY_MODE_ANSWER, 2).build());

        assertTrue(synchronizer.isCopyAnswering());
        assertEquals(ServerState.AVAILABLE, answeringCopy().findServer(SERVER_ID).orElseThrow().getState());
        controller.assertNoLoadWithin(NO_LOAD_PERIOD);

        controller.publishPulse(pulse(STATE_COPY_MODE_SYNC, 2).build());
        assertFalse(synchronizer.isCopyAnswering());
    }

    @Test
    void aPulseUpdatesTheMetricsAtTheSameRevisionAndEarlierServersKeepTheirs() throws Exception {
        startAnsweringAt(1, server(SERVER_ID).build());
        Server before = answeringCopy().findServer(SERVER_ID).orElseThrow();

        controller.publishPulse(pulse(STATE_COPY_MODE_ANSWER, 1).addMetrics(metrics(SERVER_ID, 12)).build());

        assertEquals(12, answeringCopy().findServer(SERVER_ID).orElseThrow().getPlayerCount());
        assertEquals(0, before.getPlayerCount());
    }

    @Test
    void comparesRevisionNumbersAsUnsigned() throws Exception {
        long highestSigned = Long.MAX_VALUE;
        long nextUnsigned = Long.MIN_VALUE;
        startAnsweringAt(highestSigned);

        controller.publishBatch(batch(highestSigned, nextUnsigned).addServers(server(SERVER_ID)).build());

        assertTrue(answeringCopy().findServer(SERVER_ID).isPresent());
        controller.publishPulse(pulse(STATE_COPY_MODE_ANSWER, nextUnsigned).build());
        assertTrue(synchronizer.isCopyAnswering());
        controller.assertNoLoadWithin(NO_LOAD_PERIOD);
    }

    @Test
    void aWriteWaitsForTheBatchThatShowsIt() throws Exception {
        startAnsweringAt(1);
        CompletableFuture<Void> write = CompletableFuture.runAsync(
                () -> synchronizer.awaitWrite(new StateRevision(HISTORY, 2)));

        assertThrows(TimeoutException.class, () -> write.get(200, TimeUnit.MILLISECONDS));
        controller.publishBatch(batch(1, 2).build());

        write.get(1, TimeUnit.SECONDS);
        assertTrue(synchronizer.isCopyAnswering());
    }

    @Test
    void aWriteThatWaitedTooLongKeepsReadsOnHttpUntilTheCopyShowsIt() throws Exception {
        Duration changeWait = Duration.ofMillis(200);
        startAnsweringAt(1, new TestTimings().changeWait(changeWait));
        long startNanos = System.nanoTime();

        synchronizer.awaitWrite(new StateRevision(HISTORY, 3));

        assertTrue(System.nanoTime() - startNanos >= changeWait.toNanos());
        assertFalse(synchronizer.isCopyAnswering());
        controller.publishBatch(batch(1, 2).build());
        assertFalse(synchronizer.isCopyAnswering());
        controller.publishBatch(batch(2, 3).build());
        assertTrue(synchronizer.isCopyAnswering());
    }

    @Test
    void aWriteWithoutRevisionKeepsReadsOnHttpUntilANewSnapshotArrives() throws Exception {
        startAnsweringAt(1);

        synchronizer.awaitWrite(null);

        assertFalse(synchronizer.isCopyAnswering());
        controller.answerLoad(snapshot(STATE_COPY_MODE_ANSWER, 1).build());
        controller.publishPulse(pulse(STATE_COPY_MODE_ANSWER, 1).build());
        assertEquals(LoadReason.NO_REVISION, controller.awaitLoad());
        awaitCondition(synchronizer::isCopyAnswering);
    }

    @Test
    void aSnapshotThatStartedBeforeAWriteWithoutRevisionDoesNotCountAsShowingIt() throws Exception {
        synchronizer = controller.startSynchronizer(new TestTimings().build());
        assertEquals(LoadReason.START, controller.awaitLoad());

        synchronizer.awaitWrite(null);
        controller.answerLoad(snapshot(STATE_COPY_MODE_ANSWER, 1).build());
        synchronizer.awaitStartup().get(1, TimeUnit.SECONDS);

        assertFalse(synchronizer.isCopyAnswering());
        controller.answerLoad(snapshot(STATE_COPY_MODE_ANSWER, 1).build());
        controller.publishPulse(pulse(STATE_COPY_MODE_ANSWER, 1).build());
        assertEquals(LoadReason.NO_REVISION, controller.awaitLoad());
        awaitCondition(synchronizer::isCopyAnswering);
    }

    @Test
    void anEventOfAnotherHistoryGoesOnAtOnceAndTheCopyKeepsAnswering() throws Exception {
        startAnsweringAt(1);
        long startNanos = System.nanoTime();

        synchronizer.awaitEvent(new StateRevision(OTHER_HISTORY, 99));

        assertTrue(System.nanoTime() - startNanos < Duration.ofSeconds(1).toNanos());
        assertTrue(synchronizer.isCopyAnswering());
    }

    @Test
    void aBatchThatSkipsARevisionReloadsWithReasonGap() throws Exception {
        startAnsweringAt(1);

        controller.publishBatch(batch(2, 3).build());

        assertFalse(synchronizer.isCopyAnswering());
        controller.answerLoad(snapshot(STATE_COPY_MODE_ANSWER, 3).build());
        controller.publishPulse(pulse(STATE_COPY_MODE_ANSWER, 3).build());
        assertEquals(LoadReason.GAP, controller.awaitLoad());
        awaitCondition(synchronizer::isCopyAnswering);
    }

    @Test
    void aBatchTheCopyAlreadyShowsChangesNothing() throws Exception {
        startAnsweringAt(3, server(SERVER_ID).setState("AVAILABLE").build());

        controller.publishBatch(batch(1, 2).addServers(server(SERVER_ID).setState("STARTING")).build());

        assertTrue(synchronizer.isCopyAnswering());
        assertEquals(ServerState.AVAILABLE, answeringCopy().findServer(SERVER_ID).orElseThrow().getState());
        controller.assertNoLoadWithin(NO_LOAD_PERIOD);
    }

    @Test
    void aPulseOfAnotherHistoryReloadsWithReasonHistory() throws Exception {
        startAnsweringAt(1);

        controller.publishPulse(pulse(STATE_COPY_MODE_ANSWER, 1).setHistoryId(OTHER_HISTORY).build());

        assertFalse(synchronizer.isCopyAnswering());
        assertEquals(LoadReason.HISTORY, controller.awaitLoad());
    }

    @Test
    void aChecksumFaultReloadsAndASecondOneWithinTheQuietPeriodKeepsReadsOnHttpUntilItEnds() throws Exception {
        Duration quietPeriod = Duration.ofSeconds(1);
        startAnsweringAt(1, new TestTimings().checksumQuietPeriod(quietPeriod));

        controller.answerLoad(snapshot(STATE_COPY_MODE_ANSWER, 1).build());
        controller.publishPulse(pulse(STATE_COPY_MODE_ANSWER, 1).setChecksum(7).build());
        assertEquals(LoadReason.CHECKSUM, controller.awaitLoad());
        awaitCondition(synchronizer::isCopyAnswering);

        controller.answerLoad(snapshot(STATE_COPY_MODE_ANSWER, 1).build());
        long secondFaultNanos = System.nanoTime();
        controller.publishPulse(pulse(STATE_COPY_MODE_ANSWER, 1).setChecksum(7).build());
        assertEquals(LoadReason.CHECKSUM, controller.awaitLoad());

        Thread.sleep(quietPeriod.dividedBy(3));
        assertFalse(synchronizer.isCopyAnswering());
        awaitCondition(synchronizer::isCopyAnswering);
        assertTrue(System.nanoTime() - secondFaultNanos >= quietPeriod.toNanos());
    }

    @Test
    void anUnreadableBatchDropsTheCopyAndReloadsWithReasonUnreadable() throws Exception {
        startAnsweringAt(1);

        controller.publishUnreadableBatch();

        assertFalse(synchronizer.isCopyAnswering());
        controller.answerLoad(snapshot(STATE_COPY_MODE_ANSWER, 1).build());
        controller.publishPulse(pulse(STATE_COPY_MODE_ANSWER, 1).build());
        assertEquals(LoadReason.UNREADABLE, controller.awaitLoad());
        awaitCondition(synchronizer::isCopyAnswering);
    }

    @Test
    void anInterruptionStopsAnsweringUntilAPulseConfirmsTheCopy() throws Exception {
        startAnsweringAt(1);

        synchronizer.handleConnectionEvent(ConnectionListener.Events.DISCONNECTED);
        assertFalse(synchronizer.isCopyAnswering());
        synchronizer.handleConnectionEvent(ConnectionListener.Events.RECONNECTED);
        assertFalse(synchronizer.isCopyAnswering());
        controller.publishPulse(pulse(STATE_COPY_MODE_ANSWER, 1).build());

        assertTrue(synchronizer.isCopyAnswering());
        controller.assertNoLoadWithin(NO_LOAD_PERIOD);
    }

    @Test
    void aBatchMissedDuringAnInterruptionReloadsWithReasonInterruption() throws Exception {
        startAnsweringAt(1);

        synchronizer.handleConnectionEvent(ConnectionListener.Events.DISCONNECTED);
        synchronizer.handleConnectionEvent(ConnectionListener.Events.RECONNECTED);
        controller.publishPulse(pulse(STATE_COPY_MODE_ANSWER, 2).build());

        assertEquals(LoadReason.INTERRUPTION, controller.awaitLoad());
    }

    @Test
    void aSnapshotLoadedAcrossAnInterruptionAnswersOnlyAfterAPulse() throws Exception {
        synchronizer = controller.startSynchronizer(new TestTimings().build());
        assertEquals(LoadReason.START, controller.awaitLoad());

        synchronizer.handleConnectionEvent(ConnectionListener.Events.DISCONNECTED);
        synchronizer.handleConnectionEvent(ConnectionListener.Events.RECONNECTED);
        controller.answerLoad(snapshot(STATE_COPY_MODE_ANSWER, 1).build());
        synchronizer.awaitStartup().get(1, TimeUnit.SECONDS);

        assertFalse(synchronizer.isCopyAnswering());
        controller.publishPulse(pulse(STATE_COPY_MODE_ANSWER, 1).build());
        assertTrue(synchronizer.isCopyAnswering());
    }

    @Test
    void stopsAnsweringWhileTheBrokerConnectionIsDown() throws Exception {
        startAnsweringAt(1);

        controller.broker().setStatus(Connection.Status.DISCONNECTED);
        assertFalse(synchronizer.isCopyAnswering());
        controller.broker().setStatus(Connection.Status.CONNECTED);
        assertTrue(synchronizer.isCopyAnswering());
    }

    @Test
    void stopsAnsweringWhenNoPulseConfirmedTheCopyInTime() throws Exception {
        Duration confirmationLifetime = Duration.ofMillis(300);
        long startNanos = System.nanoTime();
        startAnsweringAt(1, new TestTimings().confirmationLifetime(confirmationLifetime));

        awaitCondition(() -> !synchronizer.isCopyAnswering());

        assertTrue(System.nanoTime() - startNanos >= confirmationLifetime.toNanos());
        controller.publishPulse(pulse(STATE_COPY_MODE_ANSWER, 1).build());
        assertTrue(synchronizer.isCopyAnswering());
    }

    @Test
    void theCopyKeepsAnsweringDuringThePeriodicRefresh() throws Exception {
        Duration refreshInterval = Duration.ofMillis(200);
        startAnsweringAt(1, new TestTimings().refreshInterval(refreshInterval));
        Thread.sleep(refreshInterval.plusMillis(50));

        controller.publishPulse(pulse(STATE_COPY_MODE_ANSWER, 1).build());

        assertEquals(LoadReason.REFRESH, controller.awaitLoad());
        assertTrue(synchronizer.isCopyAnswering());
        controller.answerLoad(snapshot(STATE_COPY_MODE_ANSWER, 1).build());
    }

    @Test
    void failedLoadsWaitLongerEachTime() throws Exception {
        List<Duration> backoff = List.of(Duration.ofMillis(100), Duration.ofMillis(200), Duration.ofMillis(300));
        for (int i = 0; i < 5; i++) {
            controller.failLoad();
        }
        synchronizer = controller.startSynchronizer(
                new TestTimings().loadBackoff(backoff.toArray(Duration[]::new)).build());

        List<LoadRequest> loads = new ArrayList<>();
        try (PulseSender ignored = new PulseSender(pulse(STATE_COPY_MODE_ANSWER, 1).build())) {
            for (int i = 0; i < 5; i++) {
                loads.add(controller.awaitLoadRequest());
            }
        }

        List<Duration> minimumGaps = List.of(backoff.get(0), backoff.get(1), backoff.get(2), backoff.get(2));
        for (int i = 0; i < minimumGaps.size(); i++) {
            assertEquals(LoadReason.START, loads.get(i + 1).reason());
            Duration gap = Duration.ofNanos(loads.get(i + 1).requestNanos() - loads.get(i).requestNanos());
            assertTrue(gap.compareTo(minimumGaps.get(i)) >= 0, "load " + (i + 2) + " came after " + gap);
        }
    }

    @Test
    void loadsThatPulsesContradictWaitBeforeTheNextOneToo() throws Exception {
        Duration backoff = Duration.ofMillis(300);
        controller.answerLoad(snapshot(STATE_COPY_MODE_ANSWER, 1).build());
        controller.answerLoad(snapshot(STATE_COPY_MODE_ANSWER, 1).build());
        controller.answerLoad(snapshot(STATE_COPY_MODE_ANSWER, 1).build());
        synchronizer = controller.startSynchronizer(new TestTimings().loadBackoff(backoff).build());
        synchronizer.awaitStartup().get(1, TimeUnit.SECONDS);

        List<LoadRequest> loads = new ArrayList<>();
        loads.add(controller.awaitLoadRequest());
        // Each pulse names a revision that the loaded snapshots lack.
        try (PulseSender ignored = new PulseSender(pulse(STATE_COPY_MODE_ANSWER, 2).build())) {
            loads.add(controller.awaitLoadRequest());
            loads.add(controller.awaitLoadRequest());
        }

        for (int i = 1; i < loads.size(); i++) {
            assertEquals(LoadReason.GAP, loads.get(i).reason());
            Duration gap = Duration.ofNanos(loads.get(i).requestNanos() - loads.get(i - 1).requestNanos());
            assertTrue(gap.compareTo(backoff) >= 0, "load " + (i + 1) + " came after " + gap);
        }
    }

    @Test
    void aRefusedLoadStopsAllLoads() throws Exception {
        controller.refuseLoad();
        synchronizer = controller.startSynchronizer(new TestTimings().build());
        synchronizer.awaitStartup().get(1, TimeUnit.SECONDS);
        assertEquals(LoadReason.START, controller.awaitLoad());

        controller.publishPulse(pulse(STATE_COPY_MODE_ANSWER, 1).build());
        controller.publishPulse(pulse(STATE_COPY_MODE_ANSWER, 2).build());

        controller.assertNoLoadWithin(NO_LOAD_PERIOD);
        assertFalse(synchronizer.isCopyAnswering());
    }

    @Test
    void closeLetsWaitingWritesGoOnAndUnsubscribes() throws Exception {
        startAnsweringAt(1);
        CompletableFuture<Void> write = CompletableFuture.runAsync(
                () -> synchronizer.awaitWrite(new StateRevision(HISTORY, 5)));
        assertThrows(TimeoutException.class, () -> write.get(200, TimeUnit.MILLISECONDS));

        synchronizer.close();

        write.get(1, TimeUnit.SECONDS);
        assertFalse(synchronizer.isCopyAnswering());
        assertFalse(controller.broker().isSubscribed(NETWORK_ID + ".state.v1.batch"));
        assertFalse(controller.broker().isSubscribed(NETWORK_ID + ".state.v1.pulse"));
    }

    private void startAnsweringAt(long revisionNumber, StateServer... servers)
            throws Exception {
        startAnsweringAt(revisionNumber, new TestTimings(), servers);
    }

    private void startAnsweringAt(long revisionNumber, TestTimings timings,
                                  StateServer... servers) throws Exception {
        controller.answerLoad(snapshot(STATE_COPY_MODE_ANSWER, revisionNumber).addAllServers(List.of(servers)).build());
        synchronizer = controller.startSynchronizer(timings.build());
        synchronizer.awaitStartup().get(1, TimeUnit.SECONDS);
        assertEquals(LoadReason.START, controller.awaitLoad());
        assertTrue(synchronizer.isCopyAnswering());
    }

    private NetworkCopy answeringCopy() {
        return synchronizer.getAnsweringCopy().join();
    }

    private static void awaitCondition(BooleanSupplier condition) throws InterruptedException {
        long deadline = System.nanoTime() + Duration.ofSeconds(5).toNanos();
        while (!condition.getAsBoolean()) {
            if (System.nanoTime() - deadline > 0) {
                throw new AssertionError("The condition did not become true within 5 seconds");
            }
            Thread.sleep(5);
        }
    }

    /**
     * Publishes a pulse every 20 milliseconds, as often as a test needs, from its own thread like the broker.
     */
    private final class PulseSender implements AutoCloseable {

        private final AtomicBoolean running = new AtomicBoolean(true);
        private final Thread thread;

        PulseSender(StatePulse pulse) {
            this.thread = Thread.ofVirtual().start(() -> {
                while (running.get()) {
                    controller.publishPulse(pulse);
                    sleepQuietly();
                }
            });
        }

        @Override
        public void close() throws InterruptedException {
            running.set(false);
            thread.join();
        }

        private static void sleepQuietly() {
            try {
                Thread.sleep(20);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
    }
}
