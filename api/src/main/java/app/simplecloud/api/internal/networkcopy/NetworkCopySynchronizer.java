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
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.LongSupplier;
import java.util.logging.Logger;

/**
 * Keeps the network copy in step with the controller: loads it over HTTP, applies the change messages from NATS,
 * and hands out the current contents to reads.
 */
public final class NetworkCopySynchronizer {
    private static final Logger LOGGER = Logger.getLogger(NetworkCopySynchronizer.class.getName());
    private static final Duration PULSE_SILENCE_LIMIT = Duration.ofSeconds(15);
    private static final Duration REVISION_WAIT_LIMIT = Duration.ofSeconds(3);
    private static final Duration REVISION_POLL_INTERVAL = Duration.ofMillis(20);
    private static final Duration LOAD_TIME_LIMIT = Duration.ofSeconds(10);
    private static final Duration FRESH_LOAD_INTERVAL = Duration.ofMinutes(30);

    private final OkHttpClient httpClient;
    private final Request snapshotRequest;
    private final String networkId;
    private final LongSupplier nanoClock;
    private @Nullable Connection natsConnection;
    private @Nullable Dispatcher natsDispatcher;

    // Changed only inside handlePulse and handleBatch.
    private @Nullable NetworkCopy networkCopy;
    private boolean loadRefused;
    private long lastLoadNanos;
    private long interruptionCountBeforeLastLoad;

    // Read by any thread.
    private volatile @Nullable NetworkContents latestContents;
    private volatile @Nullable HandledPulse lastHandledPulse;
    private final AtomicLong interruptionCount = new AtomicLong();
    private final AtomicReference<StateRevision> highestKnownRevision = new AtomicReference<>();

    // Lets a test run a pulse, or a read, between the two accesses whose order currentContents relies on.
    Runnable betweenPulseAndContents = () -> {
    };

    private record HandledPulse(long handledAtNanos, long interruptionCountAtStart) {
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
        this(httpClient, controllerUrl, networkId, networkSecret, System::nanoTime);
    }

    NetworkCopySynchronizer(OkHttpClient httpClient, String controllerUrl, String networkId, String networkSecret, LongSupplier nanoClock) {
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
    }

    /**
     * A synchronizer that never has contents, for API objects built without a shared runtime.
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
        String subjectRoot = networkId + ".state.v1.";
        // One dispatcher for both subjects, so batches and pulses arrive in the order the controller sent them.
        natsDispatcher = natsConnection.createDispatcher();
        natsDispatcher.subscribe(subjectRoot + "batch", this::handleBatchMessage);
        natsDispatcher.subscribe(subjectRoot + "pulse", this::handlePulseMessage);
        this.natsConnection = natsConnection;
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
        // The handled pulse first: handlePulse writes the contents before it, so contents read after it are at least as new.
        HandledPulse pulse = lastHandledPulse;
        betweenPulseAndContents.run();
        NetworkContents contents = latestContents;
        if (pulse == null || contents == null) {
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
        if (lacksKnownRevision(contents)) {
            return null;
        }
        return contents;
    }

    /**
     * Returns when the copy holds this revision, or after 3 seconds. From then on, a copy of its epoch answers only
     * while it holds it. Returns at once for null, or while reads go to the controller.
     */
    public void waitUntilCopyHolds(@Nullable StateRevision stateRevision) {
        if (stateRevision == null) {
            return;
        }
        waitUpToLimitUntilCopyHolds(stateRevision);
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
            try {
                switch (choosePulseAction(pulse, interruptionCountAtStart)) {
                    case TAKE_METRICS -> networkCopy.replaceMetrics(pulse.getMetricsList());
                    case LOAD_WHILE_ANSWERING -> replaceCopyFromSnapshot(interruptionCountAtStart);
                    case STOP_ANSWERING_AND_LOAD -> stopAnsweringAndReplaceCopy(interruptionCountAtStart);
                }
                latestContents = networkCopy.buildContents();
                betweenPulseAndContents.run();
                lastHandledPulse = new HandledPulse(nanoClock.getAsLong(), interruptionCountAtStart);
            } catch (SnapshotRefusedException e) {
                // The controller gives the full state only to the network password. A JWT never gets it.
                loadRefused = true;
                networkCopy = null;
                latestContents = null;
                LOGGER.warning("Network copy is off for this connection: the controller refuses the network state to this credential");
            } catch (IOException | RuntimeException e) {
                forgetCopy("the network state could not be loaded or read: " + e);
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
            latestContents = networkCopy.buildContents();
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
        // jnats keeps a pulse queued before an interruption and hands it over after it, at the copy's revision
        // although batches were lost. A load fetched after the interruption holds them.
        boolean interruptedSinceLoad = interruptionCountAtStart != interruptionCountBeforeLastLoad;
        if (otherEpoch || pulseIsAheadOfCopy || interruptedSinceLoad) {
            return PulseAction.STOP_ANSWERING_AND_LOAD;
        }
        // A fresh load limits how long a change that never reached the copy can stay wrong.
        long nanosSinceLoad = nanoClock.getAsLong() - lastLoadNanos;
        boolean lastLoadIsOld = nanosSinceLoad >= FRESH_LOAD_INTERVAL.toNanos();
        if (lastLoadIsOld) {
            return PulseAction.LOAD_WHILE_ANSWERING;
        }
        return PulseAction.TAKE_METRICS;
    }

    // Answers stop before the load, which can take up to 10 seconds, because the copy is wrong or, after an
    // interruption, may be.
    private void stopAnsweringAndReplaceCopy(long interruptionCountBeforeLoad) throws IOException {
        latestContents = null;
        replaceCopyFromSnapshot(interruptionCountBeforeLoad);
    }

    private void replaceCopyFromSnapshot(long interruptionCountBeforeLoad) throws IOException {
        networkCopy = fetchSnapshotCopy();
        lastLoadNanos = nanoClock.getAsLong();
        interruptionCountBeforeLastLoad = interruptionCountBeforeLoad;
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

    private void forgetCopy(String reason) {
        if (networkCopy != null) {
            LOGGER.info("Network copy dropped, reads go to the controller: " + reason);
        }
        networkCopy = null;
        latestContents = null;
    }

    private void waitUpToLimitUntilCopyHolds(StateRevision stateRevision) {
        // The real time, not the synchronizer's clock: the loop sleeps in real time.
        long waitStartNanos = System.nanoTime();
        while (answeringCopyLacks(stateRevision)) {
            long waitedNanos = System.nanoTime() - waitStartNanos;
            boolean waitedLongEnough = waitedNanos >= REVISION_WAIT_LIMIT.toNanos();
            if (waitedLongEnough) {
                return;
            }
            boolean interrupted = sleepAndCheckInterrupted(REVISION_POLL_INTERVAL);
            if (interrupted) {
                return;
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

    // Epochs are compared only for equality, so a revision of another epoch replaces the known one.
    private static StateRevision pickHigherRevision(@Nullable StateRevision known, StateRevision told) {
        if (known == null || known.epoch() != told.epoch()) {
            return told;
        }
        int toldComparedToKnown = Long.compareUnsigned(told.revision(), known.revision());
        return toldComparedToKnown > 0 ? told : known;
    }

    private boolean lacksKnownRevision(NetworkContents contents) {
        StateRevision knownRevision = highestKnownRevision.get();
        if (knownRevision == null) {
            return false;
        }
        // A known revision of another epoch does not count: pulses handle a change of epoch.
        boolean sameEpoch = knownRevision.epoch() == contents.epoch();
        return sameEpoch && !holdsRevision(contents, knownRevision);
    }

    private static boolean holdsRevision(NetworkContents contents, StateRevision stateRevision) {
        boolean sameEpoch = contents.epoch() == stateRevision.epoch();
        int contentsComparedToRevision = Long.compareUnsigned(contents.revision(), stateRevision.revision());
        return sameEpoch && contentsComparedToRevision >= 0;
    }

    // The interrupt stays set for the caller.
    private static boolean sleepAndCheckInterrupted(Duration duration) {
        try {
            Thread.sleep(duration);
            return false;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return true;
        }
    }
}
