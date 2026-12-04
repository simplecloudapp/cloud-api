package app.simplecloud.api.internal.networkcopy;

import app.simplecloud.api.internal.web.Identifiers;
import build.buf.gen.simplecloud.controller.v2.NetworkState;
import build.buf.gen.simplecloud.controller.v2.StateBatch;
import build.buf.gen.simplecloud.controller.v2.StateCopyMode;
import build.buf.gen.simplecloud.controller.v2.StatePulse;
import com.google.protobuf.InvalidProtocolBufferException;
import io.nats.client.Connection;
import io.nats.client.Dispatcher;
import io.nats.client.Message;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.io.InterruptedIOException;
import java.net.HttpURLConnection;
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
 * <p>The copy answers only while all of these hold, which {@link #currentContents()} checks in this order:
 * <ol>
 *   <li>A copy exists.</li>
 *   <li>The last handled pulse had copy mode ANSWER.</li>
 *   <li>That pulse was handled at most 15 seconds ago.</li>
 *   <li>The NATS connection had no interruption since that pulse began.</li>
 *   <li>The NATS connection was CONNECTED when that pulse ended.</li>
 *   <li>The NATS connection is CONNECTED now.</li>
 *   <li>The copy holds every revision that {@link #awaitAndRequireRevision} requires.</li>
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
    private static final Logger LOGGER = Logger.getLogger(NetworkCopySynchronizer.class.getName());
    private static final Duration PULSE_SILENCE_LIMIT = Duration.ofSeconds(15);
    private static final Duration REVISION_WAIT_LIMIT = Duration.ofSeconds(3);
    private static final Duration LOAD_TIME_LIMIT = Duration.ofSeconds(10);
    private static final Duration SHORTEST_FRESH_LOAD_INTERVAL = Duration.ofMinutes(25);
    private static final Duration LONGEST_FRESH_LOAD_INTERVAL = Duration.ofMinutes(35);
    private static final Duration FIRST_LOAD_RETRY_DELAY = Duration.ofSeconds(5);
    private static final Duration LONGEST_LOAD_RETRY_DELAY = Duration.ofMinutes(5);
    private static final Duration CHECKSUM_LOAD_INTERVAL = Duration.ofMinutes(10);
    private static final Duration LONGEST_LOAD_PAUSE = Duration.ofSeconds(3);
    private static final String LOAD_REASON_HEADER = "X-SC-State-Load-Reason";

    private final OkHttpClient httpClient;
    private final Request snapshotRequest;
    private final String networkId;
    private final LongSupplier nanoClock;
    private final RandomGenerator random;
    private final LoadPause loadPause;
    private @Nullable Dispatcher natsDispatcher;

    // Changed only inside handlePulse and handleBatch.
    private @Nullable NetworkCopy networkCopy;
    private boolean loadRefused;
    // Why the copy was dropped. A retry after a failed load keeps the reason of the load that failed.
    private LoadReason nextLoadReason = LoadReason.START;
    private long lastLoadNanos;
    private long freshLoadIntervalNanos;
    private long interruptionCountBeforeLastLoad;
    private @Nullable Long lastChecksumLoadNanos;
    private Duration delayBeforeNextLoad = Duration.ZERO;
    private long lastFailedPulseNanos;

    // Read by any thread.
    private volatile @Nullable Connection natsConnection;
    // Replaced only inside handlePulse and handleBatch. A handled pulse is written only together with its contents.
    private volatile ContentsAndPulse contentsAndPulse = new ContentsAndPulse(null, null);
    private final AtomicLong interruptionCount = new AtomicLong();
    // Goes up right before each snapshot request is sent, so a copy whose load number is above a value read
    // earlier was asked for after that read.
    private final AtomicLong loadsBegun = new AtomicLong();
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
        this(httpClient, controllerUrl, networkId, networkSecret, System::nanoTime, new Random(), Thread::sleep);
    }

    NetworkCopySynchronizer(OkHttpClient httpClient,
                            String controllerUrl,
                            String networkId,
                            String networkSecret,
                            LongSupplier nanoClock,
                            RandomGenerator random,
                            LoadPause loadPause) {
        this.httpClient = httpClient.newBuilder().callTimeout(LOAD_TIME_LIMIT).build();
        this.snapshotRequest = new Request.Builder()
                .url(controllerUrl + "/v0/network-state")
                .header("X-Network-ID", networkId)
                .header("X-Network-Credential", networkSecret)
                .header("Accept", "application/x-protobuf")
                .build();
        // Lower case, as the controller writes it in its subjects and lists.
        this.networkId = networkId.toLowerCase(Locale.ROOT);
        this.nanoClock = nanoClock;
        this.random = random;
        this.loadPause = loadPause;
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
    public void start(Connection natsConnection) {
        if (!Identifiers.isUuid(networkId)) {
            // The controller publishes under the network's UUID. An instance set up with another id gets no messages.
            return;
        }
        // Before the subscriptions, so the first pulse already sees whether the connection is up.
        this.natsConnection = natsConnection;
        String subjectRoot = networkId + ".state.v1.";
        // One dispatcher for both subjects, so batches and pulses arrive in the order the controller sent them.
        natsDispatcher = natsConnection.createDispatcher();
        natsDispatcher.subscribe(subjectRoot + "batch", this::handleBatchMessage);
        natsDispatcher.subscribe(subjectRoot + "pulse", this::handlePulseMessage);
    }

    /**
     * Ends the subscriptions; does nothing on a synchronizer that was never started.
     */
    public void close() {
        if (natsDispatcher == null) {
            return;
        }
        try {
            natsConnection.closeDispatcher(natsDispatcher);
        } catch (IllegalStateException connectionAlreadyClosed) {
            // A closed connection has no subscriptions left, so there is nothing to end.
        }
    }

    /**
     * The current contents, or null while reads must go to the controller.
     */
    public @Nullable NetworkContents currentContents() {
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
     * or while reads go to the controller.
     */
    public void awaitAndRequireRevision(@Nullable StateRevision stateRevision) {
        if (stateRevision == null) {
            return;
        }
        long loadsBegunWhenTold = loadsBegun.get();
        awaitRevisionUpToLimit(new RequiredRevision(stateRevision, loadsBegunWhenTold));
        // After the wait: a copy that lacks a required revision stops answering, which would end the wait at once.
        requiredRevisions.updateAndGet(storedRevisions -> storedRevisions.learn(stateRevision, loadsBegunWhenTold));
    }

    /**
     * Call at the start and at the end of each interruption of the NATS connection. Batches may be lost until it
     * ends, also after a load during it. So the next pulse whose handling begins after this call loads, and only
     * such a pulse lets the copy answer again. Does not wait for a pulse that is being handled.
     */
    public void stopAnsweringUntilNextPulseLoads() {
        interruptionCount.incrementAndGet();
        endRevisionWaitsThatAreOver();
    }

    private void handlePulseMessage(Message message) {
        StatePulse pulse;
        try {
            pulse = StatePulse.parseFrom(message.getData());
        } catch (InvalidProtocolBufferException e) {
            LOGGER.warning("Ignored a network state pulse that could not be read: " + e);
            return;
        }
        handlePulse(pulse);
    }

    private void handleBatchMessage(Message message) {
        StateBatch batch;
        try {
            batch = StateBatch.parseFrom(message.getData());
        } catch (InvalidProtocolBufferException e) {
            LOGGER.warning("Ignored a network state batch that could not be read: " + e);
            return;
        }
        handleBatch(batch);
    }

    // Locked like handleBatch: while the NATS connection is replaced, two NATS threads can deliver for a moment.
    void handlePulse(StatePulse pulse) {
        // Before the lock, which a pulse may wait for: an interruption while it waits or loads keeps answers off.
        long interruptionCountAtStart = interruptionCount.get();
        synchronized (this) {
            if (loadRefused) {
                return;
            }
            if (!keepsCopy(pulse.getCopyMode())) {
                // Turned on again, the copy loads as on a start: nothing about it was wrong.
                forgetCopy(LoadReason.START, "the controller turned network copies off");
                return;
            }
            @Nullable LoadReason loadReason = chooseLoadReason(pulse, interruptionCountAtStart);
            if (loadReason == LoadReason.CHECKSUM && networkCopy != null) {
                forgetCopyWithOtherChecksum(pulse);
            }
            // Without a copy the pulse would load. A copy kept after a failed fresh load goes on taking pulses: only
            // its fresh load waits, and a pulse that shows the copy wrong loads at once.
            if (networkCopy == null && !isLoadWithoutCopyDue(loadReason)) {
                return;
            }
            try {
                NetworkContents contents;
                if (loadReason == null) {
                    contents = buildContentsWithMetrics(pulse);
                } else if (loadReason == LoadReason.REFRESH) {
                    contents = loadContentsOrKeepCopy(pulse, interruptionCountAtStart);
                } else {
                    contents = stopAnsweringAndLoadContents(loadReason, interruptionCountAtStart);
                }
                boolean connectedAtEnd = isNatsConnected();
                HandledPulse handledPulse = new HandledPulse(nanoClock.getAsLong(), interruptionCountAtStart, connectedAtEnd, pulse.getCopyMode());
                replaceContentsAndPulse(contents, handledPulse);
            } catch (SnapshotRefusedException e) {
                // The controller gives the full state only to the network password. A JWT never gets it.
                loadRefused = true;
                networkCopy = null;
                replaceContents(null);
                LOGGER.warning("Network copy is off for this connection: the controller refuses the network state to this credential");
            } catch (IOException | RuntimeException e) {
                postponeNextLoad();
                String failure = "the network state could not be loaded or read: " + e;
                // forgetCopy logs only when it drops a copy; without this line a copy that never loads has no trace.
                if (networkCopy == null) {
                    LOGGER.info("Network copy not loaded, reads go to the controller: " + failure);
                }
                // A failed fresh load keeps the copy, so what failed here is reading the copy or the pulse's metrics.
                boolean loadFailed = loadReason != null && loadReason != LoadReason.REFRESH;
                forgetCopy(loadFailed ? loadReason : LoadReason.UNREADABLE, failure);
            }
        }
    }

    synchronized void handleBatch(StateBatch batch) {
        if (networkCopy == null) {
            return;
        }
        boolean otherHistory = batch.getHistoryId() != networkCopy.historyId();
        if (otherHistory) {
            forgetCopy(LoadReason.HISTORY, "a change message of another history id came");
            return;
        }
        int baseComparedToCopy = Long.compareUnsigned(batch.getBaseRevision(), networkCopy.revision());
        boolean startsAfterCopy = baseComparedToCopy > 0;
        if (startsAfterCopy) {
            forgetCopy(LoadReason.GAP, "a change message starts after the copy's revision");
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
            forgetCopy(LoadReason.UNREADABLE, "a change message could not be read: " + e);
        }
    }

    // Null when the pulse brings only its metrics. Only a load for REFRESH keeps the copy answering meanwhile.
    private @Nullable LoadReason chooseLoadReason(StatePulse pulse, long interruptionCountAtStart) {
        if (networkCopy == null) {
            return nextLoadReason;
        }
        boolean otherHistory = pulse.getHistoryId() != networkCopy.historyId();
        // Only a load begun after such a revision was learned holds it. Without this, a late event of an ended
        // history would keep answers off until the next refresh load.
        boolean requiresAnotherHistory = requiredRevisions.get()
                .hasUnheldRevisionOfAnotherHistory(networkCopy.historyId(), networkCopy.loadNumber());
        if (otherHistory || requiresAnotherHistory) {
            return LoadReason.HISTORY;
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
        // A fresh load limits how long a change that never reached the copy can stay wrong.
        long nanosSinceLoad = nanoClock.getAsLong() - lastLoadNanos;
        boolean lastLoadIsOld = nanosSinceLoad >= freshLoadIntervalNanos;
        if (lastLoadIsOld && !isWaitingToRetryLoad()) {
            return LoadReason.REFRESH;
        }
        return null;
    }

    private void forgetCopyWithOtherChecksum(StatePulse pulse) {
        long copyChecksum = networkCopy.computeChecksum();
        LOGGER.warning("Network copy differs from the controller at revision " + Long.toUnsignedString(networkCopy.revision())
                + ": the controller's checksum is " + Long.toHexString(pulse.getChecksum())
                + ", the copy's " + Long.toHexString(copyChecksum));
        forgetCopy(LoadReason.CHECKSUM, "its checksum differs from the controller's");
    }

    private NetworkContents buildContentsWithMetrics(StatePulse pulse) {
        networkCopy.replaceMetrics(pulse.getMetricsList());
        return networkCopy.buildContents();
    }

    // A failed fresh load keeps the copy, which nothing showed to be wrong. Dropping it would turn the copies of all
    // clients off at once when the controller fails for a moment.
    private NetworkContents loadContentsOrKeepCopy(StatePulse pulse, long interruptionCountBeforeLoad) throws SnapshotRefusedException {
        try {
            return loadFreshCopyAndBuildContents(LoadReason.REFRESH, interruptionCountBeforeLoad);
        } catch (SnapshotRefusedException e) {
            // Turns the copy off for good, as on any other load.
            throw e;
        } catch (IOException | RuntimeException e) {
            LOGGER.info("Network copy kept, its fresh load failed: " + e);
            NetworkContents keptContents = buildContentsWithMetrics(pulse);
            // After the metrics, so a pulse whose metrics fail too postpones the next load only once.
            postponeNextLoad();
            return keptContents;
        }
    }

    // Answers stop before the load, which can take up to 10 seconds, because the copy is wrong or, after an
    // interruption, may be.
    private NetworkContents stopAnsweringAndLoadContents(LoadReason loadReason, long interruptionCountBeforeLoad) throws IOException {
        replaceContents(null);
        return loadFreshCopyAndBuildContents(loadReason, interruptionCountBeforeLoad);
    }

    // Changes nothing when it fails, so a failed fresh load leaves the copy as it was.
    private NetworkContents loadFreshCopyAndBuildContents(LoadReason loadReason, long interruptionCountBeforeLoad) throws IOException {
        NetworkCopy freshCopy = fetchSnapshotCopy(loadReason);
        NetworkContents freshContents = freshCopy.buildContents();
        networkCopy = freshCopy;
        requiredRevisions.updateAndGet(storedRevisions -> storedRevisions.forgetLearnedBefore(freshCopy.loadNumber()));
        lastLoadNanos = nanoClock.getAsLong();
        // Drawn for each load, so the clients that loaded together after a history change do not load together again.
        freshLoadIntervalNanos = random.nextLong(SHORTEST_FRESH_LOAD_INTERVAL.toNanos(), LONGEST_FRESH_LOAD_INTERVAL.toNanos());
        interruptionCountBeforeLastLoad = interruptionCountBeforeLoad;
        delayBeforeNextLoad = Duration.ZERO;
        return freshContents;
    }

    private NetworkCopy fetchSnapshotCopy(LoadReason loadReason) throws IOException {
        pauseBeforeLoad(loadReason);
        Request request = snapshotRequest.newBuilder()
                .header(LOAD_REASON_HEADER, loadReason.getHeaderValue())
                .build();
        long loadNumber = loadsBegun.incrementAndGet();
        if (loadReason == LoadReason.CHECKSUM) {
            lastChecksumLoadNanos = nanoClock.getAsLong();
        }
        try (Response response = httpClient.newCall(request).execute()) {
            if (response.code() == HttpURLConnection.HTTP_FORBIDDEN) {
                throw new SnapshotRefusedException();
            }
            if (!response.isSuccessful()) {
                throw new IOException("GET /v0/network-state answered " + response.code());
            }
            NetworkState snapshot = NetworkState.parseFrom(response.body().bytes());
            return NetworkCopy.createFromSnapshot(snapshot, networkId, loadNumber);
        }
    }

    private static final class SnapshotRefusedException extends IOException {
    }

    // Clients that lose their copies together, as after a failover, would otherwise load together. Starts and fresh
    // loads are spread already: clients start at different times, and each draws its time to the fresh load.
    private void pauseBeforeLoad(LoadReason loadReason) throws InterruptedIOException {
        if (loadReason == LoadReason.START || loadReason == LoadReason.REFRESH) {
            return;
        }
        Duration pause = Duration.ofNanos(random.nextLong(LONGEST_LOAD_PAUSE.toNanos()));
        try {
            loadPause.pauseFor(pause);
        } catch (InterruptedException e) {
            // The interrupt stays set for the caller.
            Thread.currentThread().interrupt();
            throw new InterruptedIOException("the pause before the network state load was interrupted");
        }
    }

    // An unknown mode, from a newer controller, turns the copy off: in doubt, reads go to the controller.
    private static boolean keepsCopy(StateCopyMode copyMode) {
        return copyMode == StateCopyMode.STATE_COPY_MODE_SYNC || copyMode == StateCopyMode.STATE_COPY_MODE_ANSWER;
    }

    // During a rollout two controller versions can render one row differently, and then every pulse would show a
    // checksum the loaded copy does not have. So a load for a checksum waits 10 minutes after the last one.
    private boolean isLoadWithoutCopyDue(LoadReason loadReason) {
        if (isWaitingToRetryLoad()) {
            return false;
        }
        if (loadReason != LoadReason.CHECKSUM || lastChecksumLoadNanos == null) {
            return true;
        }
        long nanosSinceChecksumLoad = nanoClock.getAsLong() - lastChecksumLoadNanos;
        return nanosSinceChecksumLoad >= CHECKSUM_LOAD_INTERVAL.toNanos();
    }

    // Keeps a load or a read of the network state that always fails from asking the controller on every pulse,
    // from every client.
    private boolean isWaitingToRetryLoad() {
        if (delayBeforeNextLoad.isZero()) {
            return false;
        }
        long nanosSinceFailedPulse = nanoClock.getAsLong() - lastFailedPulseNanos;
        return nanosSinceFailedPulse < delayBeforeNextLoad.toNanos();
    }

    private void postponeNextLoad() {
        Duration doubledDelay = delayBeforeNextLoad.multipliedBy(2);
        Duration nextDelay = delayBeforeNextLoad.isZero() ? FIRST_LOAD_RETRY_DELAY : doubledDelay;
        boolean nextDelayIsTooLong = nextDelay.compareTo(LONGEST_LOAD_RETRY_DELAY) > 0;
        delayBeforeNextLoad = nextDelayIsTooLong ? LONGEST_LOAD_RETRY_DELAY : nextDelay;
        lastFailedPulseNanos = nanoClock.getAsLong();
    }

    private boolean isNatsConnected() {
        Connection connection = natsConnection;
        if (connection == null) {
            return false;
        }
        return connection.getStatus() == Connection.Status.CONNECTED;
    }

    private void forgetCopy(LoadReason nextLoadReason, String cause) {
        if (networkCopy != null) {
            LOGGER.info("Network copy dropped, reads go to the controller: " + cause);
        }
        networkCopy = null;
        this.nextLoadReason = nextLoadReason;
        replaceContents(null);
    }

    private void replaceContents(@Nullable NetworkContents contents) {
        contentsAndPulse = new ContentsAndPulse(contents, contentsAndPulse.lastHandledPulse());
        endRevisionWaitsThatAreOver();
    }

    private void replaceContentsAndPulse(NetworkContents contents, HandledPulse handledPulse) {
        contentsAndPulse = new ContentsAndPulse(contents, handledPulse);
        endRevisionWaitsThatAreOver();
    }

    private void endRevisionWaitsThatAreOver() {
        synchronized (revisionWaitMonitor) {
            revisionWaitMonitor.notifyAll();
        }
    }

    private void awaitRevisionUpToLimit(RequiredRevision toldRevision) {
        // The real time, not the synchronizer's clock: the wait sleeps in real time.
        long waitEndNanos = System.nanoTime() + REVISION_WAIT_LIMIT.toNanos();
        // The check and the sleep hold the monitor, so no change between them is missed.
        synchronized (revisionWaitMonitor) {
            while (answeringCopyLacks(toldRevision)) {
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

    private boolean answeringCopyLacks(RequiredRevision toldRevision) {
        NetworkContents contents = currentContents();
        if (contents == null) {
            // Reads go to the controller then, so there is nothing to wait for.
            return false;
        }
        return !toldRevision.isHeldBy(contents);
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
