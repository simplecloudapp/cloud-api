package app.simplecloud.api.internal.networkcopy;

import app.simplecloud.api.internal.networkcopy.SnapshotLoader.SnapshotRefusedException;
import app.simplecloud.api.internal.web.Identifiers;
import build.buf.gen.simplecloud.controller.v2.StateBatch;
import build.buf.gen.simplecloud.controller.v2.StateCopyMode;
import build.buf.gen.simplecloud.controller.v2.StatePulse;
import com.google.protobuf.InvalidProtocolBufferException;
import io.nats.client.Connection;
import io.nats.client.Dispatcher;
import io.nats.client.Message;
import okhttp3.OkHttpClient;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.time.Duration;
import java.util.Locale;
import java.util.Random;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.LongSupplier;
import java.util.logging.Logger;
import java.util.random.RandomGenerator;

public final class NetworkCopySynchronizer {
    static final Duration REVISION_WAIT_LIMIT = Duration.ofSeconds(3);
    private static final Logger LOGGER = Logger.getLogger(NetworkCopySynchronizer.class.getName());
    private static final Duration UNPARSABLE_MESSAGE_WARNING_INTERVAL = Duration.ofMinutes(1);

    private final SnapshotLoader snapshotLoader;
    private final String networkId;
    private final LongSupplier nanoClock;
    private final Duration revisionWaitLimit;
    private volatile @Nullable Dispatcher natsDispatcher;

    // During failover the old and new dispatchers can overlap, so both lock the synchronizer.
    private final LoadSchedule loadSchedule;
    private @Nullable NetworkCopy networkCopy;
    private boolean snapshotRefused;
    private LoadReason nextLoadReason = LoadReason.START;
    private long interruptionCountBeforeLastLoad;

    private volatile @Nullable Long lastUnparsableMessageWarningAtNanos;
    private volatile @Nullable Connection natsConnection;
    private final AtomicReference<AnswerState> answerState = new AtomicReference<>(AnswerState.NONE);
    private final AtomicLong interruptionCount = new AtomicLong();
    private final Object revisionWaitMonitor = new Object();

    public NetworkCopySynchronizer(OkHttpClient httpClient, String controllerUrl, String networkId, String networkSecret) {
        this(httpClient, controllerUrl, networkId, networkSecret, System::nanoTime, new Random(), Thread::sleep, REVISION_WAIT_LIMIT);
    }

    NetworkCopySynchronizer(OkHttpClient httpClient,
                            String controllerUrl,
                            String networkId,
                            String networkSecret,
                            LongSupplier nanoClock,
                            RandomGenerator random,
                            LoadPause loadPause,
                            Duration revisionWaitLimit) {
        this.snapshotLoader = new SnapshotLoader(httpClient, controllerUrl, networkId, networkSecret, random, loadPause);
        this.loadSchedule = new LoadSchedule(nanoClock, random);
        this.networkId = networkId.toLowerCase(Locale.ROOT);
        this.nanoClock = nanoClock;
        this.revisionWaitLimit = revisionWaitLimit;
    }

    public void start(Connection connection) {
        if (!Identifiers.isUuid(networkId)) {
            return;
        }
        natsConnection = connection;
        String subjectRoot = networkId + ".state.v1.";
        // One dispatcher for both subjects, so batches and pulses arrive in the order the controller sent them.
        Dispatcher dispatcher = connection.createDispatcher();
        dispatcher.subscribe(subjectRoot + "batch", this::handleBatchMessage);
        dispatcher.subscribe(subjectRoot + "pulse", this::handlePulseMessage);
        natsDispatcher = dispatcher;
    }

    public void close() {
        Dispatcher dispatcher = natsDispatcher;
        if (dispatcher == null) {
            return;
        }
        try {
            natsConnection.closeDispatcher(dispatcher);
        } catch (IllegalStateException connectionAlreadyClosed) {
            // A closed connection has no subscriptions left, so there is nothing to end.
        }
    }

    public @Nullable NetworkContents findAnsweringContents() {
        AnswerState state = answerState.get();
        NetworkContents contents = state.findContentsMeetingRequirements();
        if (contents == null) {
            return null;
        }
        HandledPulse pulse = state.lastHandledPulse();
        if (pulse == null || !pulse.allowsAnswersAt(nanoClock.getAsLong())) {
            return null;
        }
        if (interruptionCount.get() != pulse.interruptionCountAtStart() || !isNatsConnected()) {
            return null;
        }
        return contents;
    }

    public void awaitAndRequireRevision(@Nullable StateRevision stateRevision) {
        if (stateRevision == null || answerState.get().copyRequirements().isHistoryEnded(stateRevision.historyId())) {
            return;
        }
        RequiredRevision required = new RequiredRevision(stateRevision, snapshotLoader.countLoadsBegun());
        NetworkContents answeringContents = findAnsweringContents();
        // A batch can catch up within one history. A different history needs a snapshot.
        if (answeringContents == null || answeringContents.historyId() == stateRevision.historyId()) {
            awaitRevisionUpToLimit(required);
        }
        // Requiring the revision before waiting would turn answers off and end the wait immediately.
        answerState.updateAndGet(state -> state.withRequiredRevision(required));
    }

    public void awaitAndRequireWrite(@Nullable StateRevision writeRevision) {
        if (writeRevision != null) {
            awaitAndRequireRevision(writeRevision);
            return;
        }
        long loadsBegunWhenLearned = snapshotLoader.countLoadsBegun();
        answerState.updateAndGet(state -> state.withWriteWithoutRevision(loadsBegunWhenLearned));
    }

    // Called at both ends of an interruption. A load during the outage can still miss batches.
    public void stopAnsweringUntilNextPulseLoads() {
        interruptionCount.incrementAndGet();
        wakeRevisionWaits();
    }

    private void handlePulseMessage(Message message) {
        StatePulse pulse;
        try {
            pulse = StatePulse.parseFrom(message.getData());
        } catch (InvalidProtocolBufferException e) {
            warnOfUnparsableMessage("Ignored a network state pulse that could not be parsed: " + e);
            return;
        }
        handlePulse(pulse);
    }

    private void handleBatchMessage(Message message) {
        StateBatch batch;
        try {
            batch = StateBatch.parseFrom(message.getData());
        } catch (InvalidProtocolBufferException e) {
            warnOfUnparsableMessage("A network state batch could not be parsed: " + e);
            discardCopyAfterUnparsableBatch();
            return;
        }
        handleBatch(batch);
    }

    private synchronized void discardCopyAfterUnparsableBatch() {
        if (networkCopy != null) {
            discardCopy("a change message could not be parsed");
            scheduleReload(LoadReason.UNREADABLE);
        }
    }

    private void warnOfUnparsableMessage(String warning) {
        long nowNanos = nanoClock.getAsLong();
        Long lastWarningAtNanos = lastUnparsableMessageWarningAtNanos;
        boolean warnedRecently = lastWarningAtNanos != null
                && nowNanos - lastWarningAtNanos < UNPARSABLE_MESSAGE_WARNING_INTERVAL.toNanos();
        if (warnedRecently) {
            return;
        }
        lastUnparsableMessageWarningAtNanos = nowNanos;
        LOGGER.warning(warning);
    }

    void handlePulse(StatePulse pulse) {
        // Read the counter before the connection status and before waiting for the lock.
        // Otherwise a disconnect while waiting could look like an uninterrupted pulse.
        long interruptionsAtStart = interruptionCount.get();
        boolean connectedAtStart = isNatsConnected();
        applyPulseUnderLock(pulse, interruptionsAtStart, connectedAtStart);
    }

    private synchronized void applyPulseUnderLock(StatePulse pulse, long interruptionsAtStart, boolean connectedAtStart) {
        if (snapshotRefused) {
            return;
        }
        if (!isCopyOn(pulse.getCopyMode())) {
            discardCopy("the controller turned network copies off");
            nextLoadReason = LoadReason.START;
            return;
        }
        try {
            NetworkContents contents = updateCopyForPulse(pulse, interruptionsAtStart);
            if (contents == null) {
                return;
            }
            boolean connectedAtBothEnds = connectedAtStart && isNatsConnected();
            HandledPulse handled = new HandledPulse(
                    nanoClock.getAsLong(), interruptionsAtStart, connectedAtBothEnds, pulse.getCopyMode());
            answerState.updateAndGet(state -> state.withPulseHandled(contents, handled));
            wakeRevisionWaits();
        } catch (SnapshotRefusedException e) {
            snapshotRefused = true;
            discardCopy("the controller refuses the network state to this credential");
            LOGGER.warning("Network copy is off for this connection: the controller refuses the network state to this credential");
        } catch (RuntimeException e) {
            loadSchedule.recordFailedLoad();
            discardCopy("the network copy or the pulse could not be read: " + e);
            nextLoadReason = LoadReason.UNREADABLE;
        }
    }

    synchronized void handleBatch(StateBatch batch) {
        if (networkCopy == null) {
            return;
        }
        if (batch.getHistoryId() != networkCopy.historyId()) {
            discardCopy("a change message of another history id came");
            scheduleReload(LoadReason.HISTORY);
            return;
        }
        if (Long.compareUnsigned(batch.getBaseRevision(), networkCopy.revision()) > 0) {
            discardCopy("a change message starts after the copy's revision");
            scheduleReload(LoadReason.GAP);
            return;
        }
        if (Long.compareUnsigned(batch.getRevision(), networkCopy.revision()) <= 0) {
            return;
        }
        try {
            networkCopy.applyBatch(batch);
            replaceContents(networkCopy.buildContents());
        } catch (RuntimeException e) {
            discardCopy("a change message could not be read: " + e);
            scheduleReload(LoadReason.UNREADABLE);
        }
    }

    private @Nullable NetworkContents updateCopyForPulse(StatePulse pulse, long interruptionsAtStart)
            throws SnapshotRefusedException {
        if (networkCopy == null) {
            return loadSnapshotIfDue(interruptionsAtStart);
        }

        LoadReason reason = findRequiredReload(pulse, interruptionsAtStart);
        if (reason != null) {
            // Stop serving suspect data before the HTTP request starts.
            discardCopy("a pulse called for a load, reason " + reason.getHeaderValue());
            scheduleReload(reason);
            return loadSnapshotIfDue(interruptionsAtStart);
        }

        loadSchedule.recordAcceptedCopy();
        if (pulse.getRevision() == networkCopy.revision() && loadSchedule.isRefreshDue()) {
            return refreshOrKeepCopy(pulse, interruptionsAtStart);
        }
        return updateMetrics(pulse);
    }

    private @Nullable LoadReason findRequiredReload(StatePulse pulse, long interruptionsAtStart) {
        AnswerState state = answerState.get();
        CopyRequirements requirements = state.copyRequirements();
        if (pulse.getHistoryId() != networkCopy.historyId()
                || requirements.hasUnheldRevisionOfAnotherHistory(networkCopy.historyId(), networkCopy.loadNumber())) {
            return LoadReason.HISTORY;
        }
        if (requirements.hasUnheldWriteWithoutRevision(networkCopy.loadNumber())) {
            return LoadReason.NO_REVISION;
        }
        if (Long.compareUnsigned(pulse.getRevision(), networkCopy.revision()) > 0) {
            return LoadReason.GAP;
        }
        // NATS can deliver a queued pulse before its reconnect callback, even after losing batches.
        boolean interruptedSinceLoad = interruptionsAtStart != interruptionCountBeforeLastLoad;
        if (interruptedSinceLoad || !state.lastHandledPulse().connectedAtStartAndEnd()) {
            return LoadReason.INTERRUPTION;
        }
        // A snapshot can be ahead of the relay. Only compare checksums at the same revision.
        if (pulse.getRevision() != networkCopy.revision() || !pulse.hasChecksum()) {
            return null;
        }
        long copyChecksum = networkCopy.computeChecksum();
        if (pulse.getChecksum() != copyChecksum) {
            warnOfChecksumMismatch(pulse, copyChecksum);
            return LoadReason.CHECKSUM;
        }
        return null;
    }

    private void warnOfChecksumMismatch(StatePulse pulse, long copyChecksum) {
        LOGGER.warning("Network copy differs from the controller at revision " + Long.toUnsignedString(networkCopy.revision())
                + ": the controller's checksum is " + Long.toHexString(pulse.getChecksum())
                + ", the copy's " + Long.toHexString(copyChecksum));
    }

    private NetworkContents updateMetrics(StatePulse pulse) {
        networkCopy.replaceMetrics(pulse.getMetricsList());
        return networkCopy.buildContents();
    }

    private NetworkContents refreshOrKeepCopy(StatePulse pulse, long interruptionsAtStart)
            throws SnapshotRefusedException {
        try {
            return loadSnapshot(LoadReason.REFRESH, interruptionsAtStart);
        } catch (IOException | RuntimeException e) {
            LOGGER.info("Network copy kept, its refresh failed: " + e);
            NetworkContents contents = updateMetrics(pulse);
            loadSchedule.recordFailedRefresh();
            return contents;
        }
    }

    private @Nullable NetworkContents loadSnapshotIfDue(long interruptionsAtStart)
            throws SnapshotRefusedException {
        if (!loadSchedule.canLoad(nextLoadReason)) {
            return null;
        }
        try {
            return loadSnapshot(nextLoadReason, interruptionsAtStart);
        } catch (IOException | RuntimeException e) {
            loadSchedule.recordFailedLoad();
            LOGGER.info("Network copy not loaded, reads go to the controller: " + e);
            return null;
        }
    }

    private NetworkContents loadSnapshot(LoadReason reason, long interruptionsAtStart) throws IOException, SnapshotRefusedException {
        if (reason == LoadReason.CHECKSUM) {
            loadSchedule.recordChecksumLoad();
        }
        NetworkCopy loadedCopy = snapshotLoader.loadCopy(reason);
        NetworkContents contents = loadedCopy.buildContents();
        loadSchedule.recordLoadedCopy(reason);
        networkCopy = loadedCopy;
        interruptionCountBeforeLastLoad = interruptionsAtStart;
        return contents;
    }

    private static boolean isCopyOn(StateCopyMode copyMode) {
        return copyMode == StateCopyMode.STATE_COPY_MODE_SYNC || copyMode == StateCopyMode.STATE_COPY_MODE_ANSWER;
    }

    private boolean isNatsConnected() {
        Connection connection = natsConnection;
        if (connection == null) {
            return false;
        }
        return connection.getStatus() == Connection.Status.CONNECTED;
    }

    private void scheduleReload(LoadReason reason) {
        nextLoadReason = reason;
        loadSchedule.recordDroppedCopy(reason);
    }

    private void discardCopy(String cause) {
        if (networkCopy != null) {
            LOGGER.info("Network copy dropped, reads go to the controller: " + cause);
        }
        networkCopy = null;
        replaceContents(null);
    }

    private void replaceContents(@Nullable NetworkContents contents) {
        answerState.updateAndGet(state -> state.withContents(contents));
        wakeRevisionWaits();
    }

    private void wakeRevisionWaits() {
        synchronized (revisionWaitMonitor) {
            revisionWaitMonitor.notifyAll();
        }
    }

    private void awaitRevisionUpToLimit(RequiredRevision revision) {
        long deadline = System.nanoTime() + revisionWaitLimit.toNanos();
        synchronized (revisionWaitMonitor) {
            while (true) {
                NetworkContents contents = findAnsweringContents();
                if (contents == null || revision.isHeldBy(contents)) {
                    return;
                }
                long remaining = deadline - System.nanoTime();
                if (remaining <= 0) {
                    return;
                }
                try {
                    TimeUnit.NANOSECONDS.timedWait(revisionWaitMonitor, remaining);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    return;
                }
            }
        }
    }
}
