package app.simplecloud.api.internal.networkcopy;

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

/**
 * Keeps the network copy in step with the controller: loads it over HTTP, applies the change messages from NATS,
 * and hands out the current contents to reads.
 *
 * <p>The copy answers only while all of these hold, which {@link #findAnsweringContents()} checks in this order:
 * <ol>
 *   <li>A copy exists.</li>
 *   <li>The last handled pulse had copy mode ANSWER.</li>
 *   <li>That pulse was handled at most 15 seconds ago.</li>
 *   <li>The NATS connection had no interruption since that pulse began.</li>
 *   <li>The NATS connection was CONNECTED when that pulse ended.</li>
 *   <li>The NATS connection is CONNECTED now.</li>
 *   <li>The copy holds every revision that {@link #awaitAndRequireRevision} requires, and was loaded after every
 *       write that {@link #awaitAndRequireWrite} got without a revision.</li>
 * </ol>
 *
 * <p>Not promised:
 * <ul>
 *   <li>Commits the database lost after a failover or a restore may have been shown before.</li>
 *   <li>While two primaries accept writes, nothing holds.</li>
 *   <li>Metrics are up to one pulse, 5 seconds, old.</li>
 * </ul>
 */
public final class NetworkCopySynchronizer {
    static final Duration REVISION_WAIT_LIMIT = Duration.ofSeconds(3);
    private static final Logger LOGGER = Logger.getLogger(NetworkCopySynchronizer.class.getName());
    private static final Duration PULSE_SILENCE_LIMIT = Duration.ofSeconds(15);
    private static final Duration UNPARSABLE_MESSAGE_WARNING_INTERVAL = Duration.ofMinutes(1);

    private final SnapshotLoader snapshotLoader;
    private final String networkId;
    private final LongSupplier nanoClock;
    private final Duration revisionWaitLimit;
    private volatile @Nullable Dispatcher natsDispatcher;

    // Changed only inside handlePulse and handleBatch.
    private final LoadSchedule loadSchedule;
    private @Nullable NetworkCopy networkCopy;
    private boolean snapshotRefused;
    // Why the copy was dropped. A retry after a failed load keeps the reason of the load that failed.
    private LoadReason nextLoadReason = LoadReason.START;
    private long interruptionCountBeforeLastLoad;

    // Written only by the NATS dispatcher. While the connection is replaced, two dispatchers may both warn.
    private volatile @Nullable Long lastUnparsableMessageWarningAtNanos;

    // Read by any thread.
    private volatile @Nullable Connection natsConnection;
    // Replaced only inside handlePulse and handleBatch. A handled pulse is written only together with its contents.
    private volatile ContentsAndPulse contentsAndPulse = new ContentsAndPulse(null, null);
    private final AtomicLong interruptionCount = new AtomicLong();
    private final AtomicReference<RequiredRevisions> requiredRevisions = new AtomicReference<>(RequiredRevisions.NONE);

    // A wait for a revision sleeps on this. It is notified when the contents or the handled pulse change and when
    // the connection is interrupted. Nothing notifies it when the last pulse grows old; such a wait ends at its limit.
    private final Object revisionWaitMonitor = new Object();

    private record HandledPulse(long handledAtNanos, long interruptionCountAtStart, boolean connectedAtEnd, StateCopyMode copyMode) {
    }

    // One object, so a read never judges contents by a pulse handled after them.
    private record ContentsAndPulse(@Nullable NetworkContents contents, @Nullable HandledPulse lastHandledPulse) {
    }

    /**
     * A synchronizer that is not started yet.
     */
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
        // Lower case, as the controller writes it in its subjects.
        this.networkId = networkId.toLowerCase(Locale.ROOT);
        this.nanoClock = nanoClock;
        this.revisionWaitLimit = revisionWaitLimit;
    }

    /**
     * A synchronizer that never has contents, for API objects built without {@code SharedResources}.
     */
    public static NetworkCopySynchronizer createNeverStarted() {
        return new NetworkCopySynchronizer(new OkHttpClient(), "http://localhost", "", "");
    }

    /**
     * Subscribes to the network's batch and pulse subjects; does nothing if the network id is no UUID.
     */
    public void start(Connection connection) {
        if (!Identifiers.isUuid(networkId)) {
            // The controller publishes under the network's UUID. An instance set up with another id gets no messages.
            return;
        }
        // Before the subscriptions, so the first pulse already sees whether the connection is up.
        natsConnection = connection;
        String subjectRoot = networkId + ".state.v1.";
        // One dispatcher for both subjects, so batches and pulses arrive in the order the controller sent them.
        Dispatcher dispatcher = connection.createDispatcher();
        dispatcher.subscribe(subjectRoot + "batch", this::handleBatchMessage);
        dispatcher.subscribe(subjectRoot + "pulse", this::handlePulseMessage);
        natsDispatcher = dispatcher;
    }

    /**
     * Ends the subscriptions; does nothing on a synchronizer that was never started.
     */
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

    /**
     * The contents while the copy answers, or null while reads must go to the controller.
     */
    public @Nullable NetworkContents findAnsweringContents() {
        ContentsAndPulse current = contentsAndPulse;
        NetworkContents contents = current.contents();
        HandledPulse pulse = current.lastHandledPulse();
        if (contents == null) {
            return null;
        }
        if (pulse == null) {
            return null;
        }
        if (pulse.copyMode() != StateCopyMode.STATE_COPY_MODE_ANSWER) {
            return null;
        }
        long nanosSincePulse = nanoClock.getAsLong() - pulse.handledAtNanos();
        boolean pulseIsOld = nanosSincePulse > PULSE_SILENCE_LIMIT.toNanos();
        if (pulseIsOld) {
            return null;
        }
        boolean interruptedSincePulseBegan = interruptionCount.get() != pulse.interruptionCountAtStart();
        if (interruptedSincePulseBegan) {
            return null;
        }
        if (!pulse.connectedAtEnd()) {
            return null;
        }
        if (!isNatsConnected()) {
            return null;
        }
        if (lacksRequiredRevisions(contents)) {
            return null;
        }
        return contents;
    }

    /**
     * Waits for up to 3 seconds until the copy holds this revision or was loaded after this call began. Then it
     * requires the revision: from then on the copy answers no reader until it holds it. Returns at once for null,
     * for a revision of a history that ended for this client, or while reads go to the controller.
     */
    public void awaitAndRequireRevision(@Nullable StateRevision stateRevision) {
        if (stateRevision == null) {
            return;
        }
        // The copy holds every revision of an ended history, also when it is not answering yet.
        if (requiredRevisions.get().isHistoryEnded(stateRevision.historyId())) {
            return;
        }
        long loadsBegunWhenLearned = snapshotLoader.countLoadsBegun();
        awaitRevisionUpToLimit(new RequiredRevision(stateRevision, loadsBegunWhenLearned));
        // After the wait: a copy that lacks a required revision stops answering, which would end the wait at once.
        requiredRevisions.updateAndGet(storedRevisions -> storedRevisions.withLearned(stateRevision, loadsBegunWhenLearned));
    }

    /**
     * Waits for and requires a write this client made: by the revision its response named, as
     * {@link #awaitAndRequireRevision} does, or, when the response named none, by a load begun after this call. The
     * controller names none when it could not read its head; the copy then answers no reader until the next pulse
     * loads it again.
     */
    public void awaitAndRequireWrite(@Nullable StateRevision writeRevision) {
        if (writeRevision != null) {
            awaitAndRequireRevision(writeRevision);
            return;
        }
        long loadsBegunWhenLearned = snapshotLoader.countLoadsBegun();
        requiredRevisions.updateAndGet(storedRevisions -> storedRevisions.withWriteWithoutRevision(loadsBegunWhenLearned));
    }

    /**
     * Call at the start and at the end of each interruption of the NATS connection. Batches may be lost until it
     * ends, also after a load during it. So the next pulse whose handling begins after this call loads, and only
     * such a pulse lets the copy answer again. Does not wait for a pulse that is being handled.
     */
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
            forgetCopyForUnparsableBatch();
            return;
        }
        handleBatch(batch);
    }

    // The copy misses whatever the batch changed.
    private synchronized void forgetCopyForUnparsableBatch() {
        if (networkCopy != null) {
            dropCopy(LoadReason.UNREADABLE, "a change message could not be parsed");
        }
    }

    // A controller that sends what this client cannot parse sends it with every message.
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

    // Locked like handleBatch: while the NATS connection is replaced, two NATS threads can deliver for a moment.
    void handlePulse(StatePulse pulse) {
        // Before the lock, which a pulse may wait for: an interruption while it waits or loads keeps answers off.
        long interruptionCountAtStart = interruptionCount.get();
        synchronized (this) {
            if (snapshotRefused) {
                return;
            }
            if (!isCopyOn(pulse.getCopyMode())) {
                // Turned on again, the copy loads as on a start: nothing about it was wrong.
                forgetCopy(LoadReason.START, "the controller turned network copies off");
                return;
            }
            NetworkCopy copyBeforePulse = networkCopy;
            try {
                NetworkContents contents = networkCopy == null
                        ? loadContentsIfDue(nextLoadReason, interruptionCountAtStart)
                        : buildContentsForPulse(pulse, interruptionCountAtStart);
                if (contents == null) {
                    return;
                }
                boolean connectedAtEnd = isNatsConnected();
                HandledPulse handledPulse = new HandledPulse(nanoClock.getAsLong(), interruptionCountAtStart, connectedAtEnd, pulse.getCopyMode());
                replaceContentsAndPulse(contents, handledPulse);
                // Only once the fresh copy answers: a fresh load keeps the old copy answering until then, and the old
                // copy may lack what is forgotten here.
                boolean loaded = networkCopy != copyBeforePulse;
                if (loaded) {
                    long loadNumber = networkCopy.loadNumber();
                    long loadedHistoryId = networkCopy.historyId();
                    requiredRevisions.updateAndGet(storedRevisions -> storedRevisions.withLoadEnded(loadNumber, loadedHistoryId));
                }
            } catch (SnapshotLoader.SnapshotRefusedException e) {
                snapshotRefused = true;
                networkCopy = null;
                replaceContents(null);
                LOGGER.warning("Network copy is off for this connection: the controller refuses the network state to this credential");
            } catch (RuntimeException e) {
                // A load catches its own failures, so what failed here is reading the copy or the pulse's metrics.
                loadSchedule.recordFailedLoad();
                forgetCopy(LoadReason.UNREADABLE, "the network copy or the pulse could not be read: " + e);
            }
        }
    }

    synchronized void handleBatch(StateBatch batch) {
        if (networkCopy == null) {
            return;
        }
        boolean otherHistory = batch.getHistoryId() != networkCopy.historyId();
        if (otherHistory) {
            dropCopy(LoadReason.HISTORY, "a change message of another history id came");
            return;
        }
        int baseComparedToCopy = Long.compareUnsigned(batch.getBaseRevision(), networkCopy.revision());
        boolean startsAfterCopy = baseComparedToCopy > 0;
        if (startsAfterCopy) {
            dropCopy(LoadReason.GAP, "a change message starts after the copy's revision");
            return;
        }
        int revisionComparedToCopy = Long.compareUnsigned(batch.getRevision(), networkCopy.revision());
        boolean alreadyApplied = revisionComparedToCopy <= 0;
        if (alreadyApplied) {
            return;
        }
        try {
            networkCopy.applyBatch(batch);
            replaceContents(networkCopy.buildContents());
        } catch (RuntimeException e) {
            dropCopy(LoadReason.UNREADABLE, "a change message could not be read: " + e);
        }
    }

    // Null when the pulse leaves no contents to publish.
    private @Nullable NetworkContents buildContentsForPulse(StatePulse pulse, long interruptionCountAtStart) throws SnapshotLoader.SnapshotRefusedException {
        LoadReason loadReason = chooseLoadReason(pulse, interruptionCountAtStart);
        if (loadReason == null) {
            loadSchedule.recordAcceptedCopy();
            return buildContentsWithMetrics(pulse);
        }
        if (loadReason == LoadReason.REFRESH) {
            loadSchedule.recordAcceptedCopy();
            return loadContentsOrKeepCopy(pulse, interruptionCountAtStart);
        }
        if (loadReason == LoadReason.CHECKSUM) {
            warnOfOtherChecksum(pulse);
        }
        // Answers stop before the load, which can take up to 10 seconds, because the copy is wrong or, after an
        // interruption, may be.
        dropCopy(loadReason, "a pulse called for a load, reason " + loadReason.getHeaderValue());
        return loadContentsIfDue(loadReason, interruptionCountAtStart);
    }

    // Null when the pulse brings only its metrics. Only a load for REFRESH keeps the copy answering meanwhile.
    private @Nullable LoadReason chooseLoadReason(StatePulse pulse, long interruptionCountAtStart) {
        boolean otherHistory = pulse.getHistoryId() != networkCopy.historyId();
        // Only a load begun after such a revision was learned holds it. Without this, a late event of an ended
        // history would keep answers off until the next refresh load.
        boolean requiresAnotherHistory = requiredRevisions.get()
                .hasUnheldRevisionOfAnotherHistory(networkCopy.historyId(), networkCopy.loadNumber());
        if (otherHistory || requiresAnotherHistory) {
            return LoadReason.HISTORY;
        }
        if (requiredRevisions.get().hasUnheldWriteWithoutRevision(networkCopy.loadNumber())) {
            return LoadReason.NO_REVISION;
        }
        int pulseComparedToCopy = Long.compareUnsigned(pulse.getRevision(), networkCopy.revision());
        boolean pulseIsAheadOfCopy = pulseComparedToCopy > 0;
        if (pulseIsAheadOfCopy) {
            return LoadReason.GAP;
        }
        // jnats keeps a pulse queued before an interruption and hands it over after it. Its revision can then match
        // the copy's although batches were lost; a load fetched after the interruption holds them.
        boolean interruptedSinceLoad = interruptionCountAtStart != interruptionCountBeforeLastLoad;
        // A load while disconnected misses the batches lost after it, and the interruption that ends the outage
        // may be reported only after this pulse. There is a copy, so a pulse was handled.
        boolean lastPulseEndedDisconnected = !contentsAndPulse.lastHandledPulse().connectedAtEnd();
        if (interruptedSinceLoad || lastPulseEndedDisconnected) {
            return LoadReason.INTERRUPTION;
        }
        // A snapshot is read at the head and a pulse states the relayed revision, so this is normal after a load.
        boolean pulseIsBehindCopy = pulseComparedToCopy < 0;
        if (pulseIsBehindCopy) {
            return null;
        }
        boolean checksumDiffers = pulse.hasChecksum() && pulse.getChecksum() != networkCopy.computeChecksum();
        if (checksumDiffers) {
            return LoadReason.CHECKSUM;
        }
        if (loadSchedule.isRefreshDue()) {
            return LoadReason.REFRESH;
        }
        return null;
    }

    private void warnOfOtherChecksum(StatePulse pulse) {
        long copyChecksum = networkCopy.computeChecksum();
        LOGGER.warning("Network copy differs from the controller at revision " + Long.toUnsignedString(networkCopy.revision())
                + ": the controller's checksum is " + Long.toHexString(pulse.getChecksum())
                + ", the copy's " + Long.toHexString(copyChecksum));
    }

    private NetworkContents buildContentsWithMetrics(StatePulse pulse) {
        networkCopy.replaceMetrics(pulse.getMetricsList());
        return networkCopy.buildContents();
    }

    // A failed fresh load keeps the copy, which nothing showed to be wrong. Dropping it would turn the copies of all
    // clients off at once when the controller fails for a moment.
    private NetworkContents loadContentsOrKeepCopy(StatePulse pulse, long interruptionCountBeforeLoad) throws SnapshotLoader.SnapshotRefusedException {
        try {
            return loadFreshCopyAndBuildContents(LoadReason.REFRESH, interruptionCountBeforeLoad);
        } catch (SnapshotLoader.SnapshotRefusedException e) {
            // Turns the copy off for good, as on any other load.
            throw e;
        } catch (IOException | RuntimeException e) {
            LOGGER.info("Network copy kept, its fresh load failed: " + e);
            NetworkContents keptContents = buildContentsWithMetrics(pulse);
            // After the metrics, so a pulse whose metrics fail too records the failure only once.
            loadSchedule.recordFailedLoad();
            return keptContents;
        }
    }

    // A load waits for its retry delay, and a load for a checksum for its spacing. A copy kept after a failed fresh
    // load goes on taking pulses meanwhile.
    private @Nullable NetworkContents loadContentsIfDue(LoadReason loadReason, long interruptionCountBeforeLoad) throws SnapshotLoader.SnapshotRefusedException {
        if (loadSchedule.isWaitingToRetry()) {
            return null;
        }
        if (loadReason == LoadReason.CHECKSUM && !loadSchedule.isChecksumLoadAllowed()) {
            return null;
        }
        return loadContentsOrForgetCopy(loadReason, interruptionCountBeforeLoad);
    }

    // A failed load keeps its reason for the retry.
    private @Nullable NetworkContents loadContentsOrForgetCopy(LoadReason loadReason, long interruptionCountBeforeLoad) throws SnapshotLoader.SnapshotRefusedException {
        try {
            return loadFreshCopyAndBuildContents(loadReason, interruptionCountBeforeLoad);
        } catch (SnapshotLoader.SnapshotRefusedException e) {
            throw e;
        } catch (IOException | RuntimeException e) {
            loadSchedule.recordFailedLoad();
            LOGGER.info("Network copy not loaded, reads go to the controller: " + e);
            forgetCopy(loadReason, "its load failed");
            return null;
        }
    }

    // Changes nothing when it fails, so a failed fresh load leaves the copy as it was.
    private NetworkContents loadFreshCopyAndBuildContents(LoadReason loadReason, long interruptionCountBeforeLoad) throws IOException {
        if (loadReason == LoadReason.CHECKSUM) {
            loadSchedule.recordChecksumLoad();
        }
        NetworkCopy freshCopy = snapshotLoader.loadCopy(loadReason, isPauseBeforeLoadDue(loadReason));
        NetworkContents freshContents = freshCopy.buildContents();
        networkCopy = freshCopy;
        boolean replacesDroppedCopy = loadReason != LoadReason.START && loadReason != LoadReason.REFRESH;
        loadSchedule.recordLoadedCopy(replacesDroppedCopy);
        interruptionCountBeforeLastLoad = interruptionCountBeforeLoad;
        return freshContents;
    }

    // Clients that lose their copies together, as after a failover or when copies are turned on again, would
    // otherwise load together. The first loads of the processes and fresh loads are spread already: processes start
    // at different times, and each draws its time to the fresh load.
    private boolean isPauseBeforeLoadDue(LoadReason loadReason) {
        boolean firstLoad = snapshotLoader.countLoadsBegun() == 0;
        return !firstLoad && loadReason != LoadReason.REFRESH;
    }

    // An unknown mode, from a newer controller, turns the copy off: in doubt, reads go to the controller.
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

    private void dropCopy(LoadReason reasonForNextLoad, String cause) {
        if (showsCopyDoesNotFit(reasonForNextLoad)) {
            loadSchedule.recordDroppedCopy();
        }
        forgetCopy(reasonForNextLoad, cause);
    }

    // A copy that does not fit the controller's messages makes the next load wait as after a failed one, when no
    // pulse accepted it. An interruption or a write without a revision says nothing about the copy.
    private static boolean showsCopyDoesNotFit(LoadReason loadReason) {
        return switch (loadReason) {
            case HISTORY, GAP, CHECKSUM, UNREADABLE -> true;
            case START, INTERRUPTION, REFRESH, NO_REVISION -> false;
        };
    }

    private void forgetCopy(LoadReason reasonForNextLoad, String cause) {
        if (networkCopy != null) {
            LOGGER.info("Network copy dropped, reads go to the controller: " + cause);
        }
        networkCopy = null;
        nextLoadReason = reasonForNextLoad;
        replaceContents(null);
    }

    private void replaceContents(@Nullable NetworkContents contents) {
        contentsAndPulse = new ContentsAndPulse(contents, contentsAndPulse.lastHandledPulse());
        wakeRevisionWaits();
    }

    private void replaceContentsAndPulse(NetworkContents contents, HandledPulse handledPulse) {
        contentsAndPulse = new ContentsAndPulse(contents, handledPulse);
        wakeRevisionWaits();
    }

    private void wakeRevisionWaits() {
        synchronized (revisionWaitMonitor) {
            revisionWaitMonitor.notifyAll();
        }
    }

    private void awaitRevisionUpToLimit(RequiredRevision learnedRevision) {
        // The real time, not the synchronizer's clock: the wait sleeps in real time.
        long waitEndNanos = System.nanoTime() + revisionWaitLimit.toNanos();
        // The check and the sleep hold the monitor, so no change between them is missed.
        synchronized (revisionWaitMonitor) {
            while (answeringCopyLacks(learnedRevision)) {
                long nanosLeft = waitEndNanos - System.nanoTime();
                if (nanosLeft <= 0) {
                    return;
                }
                boolean interrupted = waitAndCheckInterrupted(nanosLeft);
                if (interrupted) {
                    return;
                }
            }
        }
    }

    private boolean answeringCopyLacks(RequiredRevision learnedRevision) {
        NetworkContents contents = findAnsweringContents();
        if (contents == null) {
            // Reads go to the controller then, so there is nothing to wait for.
            return false;
        }
        return !learnedRevision.isHeldBy(contents);
    }

    private boolean lacksRequiredRevisions(NetworkContents contents) {
        RequiredRevisions storedRevisions = requiredRevisions.get();
        return !storedRevisions.isHeldBy(contents.historyId(), contents.revision(), contents.loadNumber());
    }

    // The interrupt stays set for the caller.
    private boolean waitAndCheckInterrupted(long nanos) {
        long wholeMillis = TimeUnit.NANOSECONDS.toMillis(nanos);
        // Rounded up, because a wait of 0 milliseconds would wait without a limit.
        long millis = wholeMillis + 1;
        try {
            revisionWaitMonitor.wait(millis);
            return false;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return true;
        }
    }
}
