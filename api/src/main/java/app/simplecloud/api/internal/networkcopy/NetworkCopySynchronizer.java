package app.simplecloud.api.internal.networkcopy;

import app.simplecloud.api.internal.web.Identifiers;
import build.buf.gen.simplecloud.controller.v2.NetworkState;
import build.buf.gen.simplecloud.controller.v2.StateBatch;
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
 *   <li>It has contents: a pulse loaded it, and nothing made it forget itself since.</li>
 *   <li>The last pulse was handled at most 15 seconds ago.</li>
 *   <li>The NATS connection had no interruption since that pulse began. The first pulse to begin after an
 *       interruption loads.</li>
 *   <li>The NATS connection was CONNECTED when that pulse ended. If not, the next pulse loads.</li>
 *   <li>The NATS connection is CONNECTED now.</li>
 *   <li>The copy holds the highest revision that {@link #awaitAndRequireRevision} was given.</li>
 * </ol>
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

    private final OkHttpClient httpClient;
    private final Request snapshotRequest;
    private final String networkId;
    private final LongSupplier nanoClock;
    private final RandomGenerator random;
    private @Nullable Dispatcher natsDispatcher;

    // Changed only inside handlePulse and handleBatch.
    private @Nullable NetworkCopy networkCopy;
    private boolean loadRefused;
    private long lastLoadNanos;
    private long freshLoadIntervalNanos;
    private long interruptionCountBeforeLastLoad;
    private Duration delayBeforeNextLoad = Duration.ZERO;
    private long lastFailedPulseNanos;

    // Read by any thread.
    private volatile @Nullable Connection natsConnection;
    // Replaced only inside handlePulse and handleBatch. A handled pulse is written only together with its contents.
    private volatile ContentsAndPulse contentsAndPulse = new ContentsAndPulse(null, null);
    private final AtomicLong interruptionCount = new AtomicLong();
    private final AtomicReference<StateRevision> highestKnownRevision = new AtomicReference<>();

    // A wait for a revision sleeps on this. It is notified when the contents or the handled pulse change and when
    // the connection is interrupted. Nothing notifies it when the last pulse grows old; such a wait ends at its limit.
    private final Object revisionWaitMonitor = new Object();

    private record HandledPulse(long handledAtNanos, long interruptionCountAtStart, boolean connectedAtEnd) {
    }

    // One object, so a read never judges contents by a pulse handled after them.
    private record ContentsAndPulse(@Nullable NetworkContents contents, @Nullable HandledPulse lastHandledPulse) {
    }

    private enum PulseAction {
        TAKE_METRICS,
        LOAD_WHILE_ANSWERING,
        STOP_ANSWERING_AND_LOAD
    }

    /**
     * A synchronizer that is not started yet.
     */
    public NetworkCopySynchronizer(OkHttpClient httpClient, String controllerUrl, String networkId, String networkSecret) {
        this(httpClient, controllerUrl, networkId, networkSecret, System::nanoTime, new Random());
    }

    NetworkCopySynchronizer(OkHttpClient httpClient,
                            String controllerUrl,
                            String networkId,
                            String networkSecret,
                            LongSupplier nanoClock,
                            RandomGenerator random) {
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
        if (lacksKnownRevision(contents)) {
            return null;
        }
        return contents;
    }

    /**
     * Waits until the copy holds this revision, which means its own revision is the same or higher, for up to
     * 3 seconds. Then it requires the revision: from then on the copy answers no reader until it holds it.
     * Returns at once for null, or while reads go to the controller.
     */
    public void awaitAndRequireRevision(@Nullable StateRevision stateRevision) {
        if (stateRevision == null) {
            return;
        }
        awaitRevisionUpToLimit(stateRevision);
        // After the wait: a copy that lacks a known revision stops answering, which would end the wait at once.
        rememberKnownRevision(stateRevision);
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
            if (!pulse.getCopiesMayAnswer()) {
                forgetCopy("the controller turned copy answers off");
                return;
            }
            // Without a copy the pulse would load. A copy kept after a failed fresh load goes on taking pulses: only
            // its fresh load waits, and a pulse that shows the copy wrong loads at once.
            if (networkCopy == null && isWaitingToRetryLoad()) {
                return;
            }
            try {
                NetworkContents contents = switch (choosePulseAction(pulse, interruptionCountAtStart)) {
                    case TAKE_METRICS -> buildContentsWithMetrics(pulse);
                    case LOAD_WHILE_ANSWERING -> loadContentsOrKeepCopy(pulse, interruptionCountAtStart);
                    case STOP_ANSWERING_AND_LOAD -> stopAnsweringAndLoadContents(interruptionCountAtStart);
                };
                boolean connectedAtEnd = isNatsConnected();
                HandledPulse handledPulse = new HandledPulse(nanoClock.getAsLong(), interruptionCountAtStart, connectedAtEnd);
                replaceContentsAndPulse(contents, handledPulse);
            } catch (SnapshotRefusedException e) {
                // The controller gives the full state only to the network password. A JWT never gets it.
                loadRefused = true;
                networkCopy = null;
                replaceContents(null);
                LOGGER.warning("Network copy is off for this connection: the controller refuses the network state to this credential");
            } catch (IOException | RuntimeException e) {
                postponeNextLoad();
                String reason = "the network state could not be loaded or read: " + e;
                // forgetCopy logs only when it drops a copy; without this line a copy that never loads has no trace.
                if (networkCopy == null) {
                    LOGGER.info("Network copy not loaded, reads go to the controller: " + reason);
                }
                forgetCopy(reason);
            }
        }
    }

    synchronized void handleBatch(StateBatch batch) {
        if (networkCopy == null) {
            return;
        }
        boolean otherEpoch = batch.getEpoch() != networkCopy.epoch();
        int baseComparedToCopy = Long.compareUnsigned(batch.getBaseRevision(), networkCopy.revision());
        boolean startsAfterCopy = baseComparedToCopy > 0;
        if (otherEpoch || startsAfterCopy) {
            forgetCopy("a change message did not fit the copy");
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
            forgetCopy("a change message could not be read: " + e);
        }
    }

    private PulseAction choosePulseAction(StatePulse pulse, long interruptionCountAtStart) {
        if (networkCopy == null) {
            return PulseAction.STOP_ANSWERING_AND_LOAD;
        }
        boolean otherEpoch = networkCopy.epoch() != pulse.getEpoch();
        int pulseComparedToCopy = Long.compareUnsigned(pulse.getRevision(), networkCopy.revision());
        boolean pulseIsAheadOfCopy = pulseComparedToCopy > 0;
        // jnats keeps a pulse queued before an interruption and hands it over after it. Its revision can then match
        // the copy's although batches were lost; a load fetched after the interruption holds them.
        boolean interruptedSinceLoad = interruptionCountAtStart != interruptionCountBeforeLastLoad;
        // A load while disconnected misses the batches lost after it, and the interruption that ends the outage
        // may be reported only after this pulse. There is a copy, so a pulse was handled.
        boolean lastPulseEndedDisconnected = !contentsAndPulse.lastHandledPulse().connectedAtEnd();
        if (otherEpoch || pulseIsAheadOfCopy || interruptedSinceLoad || lastPulseEndedDisconnected) {
            return PulseAction.STOP_ANSWERING_AND_LOAD;
        }
        // A fresh load limits how long a change that never reached the copy can stay wrong.
        long nanosSinceLoad = nanoClock.getAsLong() - lastLoadNanos;
        boolean lastLoadIsOld = nanosSinceLoad >= freshLoadIntervalNanos;
        if (lastLoadIsOld && !isWaitingToRetryLoad()) {
            return PulseAction.LOAD_WHILE_ANSWERING;
        }
        return PulseAction.TAKE_METRICS;
    }

    private NetworkContents buildContentsWithMetrics(StatePulse pulse) {
        networkCopy.replaceMetrics(pulse.getMetricsList());
        return networkCopy.buildContents();
    }

    // A failed fresh load keeps the copy, which nothing showed to be wrong. Dropping it would turn the copies of all
    // clients off at once when the controller fails for a moment.
    private NetworkContents loadContentsOrKeepCopy(StatePulse pulse, long interruptionCountBeforeLoad) throws SnapshotRefusedException {
        try {
            return loadFreshCopyAndBuildContents(interruptionCountBeforeLoad);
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
    private NetworkContents stopAnsweringAndLoadContents(long interruptionCountBeforeLoad) throws IOException {
        replaceContents(null);
        return loadFreshCopyAndBuildContents(interruptionCountBeforeLoad);
    }

    // Changes nothing when it fails, so a failed fresh load leaves the copy as it was.
    private NetworkContents loadFreshCopyAndBuildContents(long interruptionCountBeforeLoad) throws IOException {
        NetworkCopy freshCopy = fetchSnapshotCopy();
        NetworkContents freshContents = freshCopy.buildContents();
        networkCopy = freshCopy;
        lastLoadNanos = nanoClock.getAsLong();
        // Drawn for each load, so the clients that loaded together after an epoch change do not load together again.
        freshLoadIntervalNanos = random.nextLong(SHORTEST_FRESH_LOAD_INTERVAL.toNanos(), LONGEST_FRESH_LOAD_INTERVAL.toNanos());
        interruptionCountBeforeLastLoad = interruptionCountBeforeLoad;
        delayBeforeNextLoad = Duration.ZERO;
        return freshContents;
    }

    private NetworkCopy fetchSnapshotCopy() throws IOException {
        try (Response response = httpClient.newCall(snapshotRequest).execute()) {
            if (response.code() == HttpURLConnection.HTTP_FORBIDDEN) {
                throw new SnapshotRefusedException();
            }
            if (!response.isSuccessful()) {
                throw new IOException("GET /v0/network-state answered " + response.code());
            }
            NetworkState snapshot = NetworkState.parseFrom(response.body().bytes());
            return NetworkCopy.createFromSnapshot(snapshot, networkId);
        }
    }

    private static final class SnapshotRefusedException extends IOException {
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

    private void forgetCopy(String reason) {
        if (networkCopy != null) {
            LOGGER.info("Network copy dropped, reads go to the controller: " + reason);
        }
        networkCopy = null;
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

    private void awaitRevisionUpToLimit(StateRevision stateRevision) {
        // The real time, not the synchronizer's clock: the wait sleeps in real time.
        long waitEndNanos = System.nanoTime() + REVISION_WAIT_LIMIT.toNanos();
        // The check and the sleep hold the monitor, so no change between them is missed.
        synchronized (revisionWaitMonitor) {
            while (answeringCopyLacks(stateRevision)) {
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

    private boolean answeringCopyLacks(StateRevision stateRevision) {
        NetworkContents contents = currentContents();
        if (contents == null) {
            // Reads go to the controller then, so there is nothing to wait for.
            return false;
        }
        return !holdsRevision(contents, stateRevision);
    }

    private void rememberKnownRevision(StateRevision stateRevision) {
        highestKnownRevision.accumulateAndGet(stateRevision, NetworkCopySynchronizer::pickHigherRevision);
    }

    private static StateRevision pickHigherRevision(@Nullable StateRevision known, StateRevision told) {
        if (known == null) {
            return told;
        }
        boolean toldIsHigher = told.compareTo(known) > 0;
        return toldIsHigher ? told : known;
    }

    private boolean lacksKnownRevision(NetworkContents contents) {
        StateRevision knownRevision = highestKnownRevision.get();
        if (knownRevision == null) {
            return false;
        }
        return !holdsRevision(contents, knownRevision);
    }

    // Relies on the controller's promise that epochs only grow. Were one to go down, a copy of the lower epoch would
    // never hold a revision known from the higher one, so reads would go to the controller.
    private static boolean holdsRevision(NetworkContents contents, StateRevision stateRevision) {
        StateRevision contentsRevision = new StateRevision(contents.epoch(), contents.revision());
        return contentsRevision.compareTo(stateRevision) >= 0;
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
