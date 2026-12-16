package app.simplecloud.api.internal.networkcopy;

import app.simplecloud.api.CloudApiException;
import app.simplecloud.api.internal.nats.NatsSubscriber;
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
import java.util.concurrent.CompletableFuture;
import java.util.logging.Logger;
import java.util.random.RandomGenerator;

public final class NetworkCopySynchronizer implements NatsSubscriber, ConnectionStatus {
    static final Duration REVISION_WAIT_LIMIT = Duration.ofSeconds(3);
    private static final Logger LOGGER = Logger.getLogger(NetworkCopySynchronizer.class.getName());
    private static final Duration UNPARSABLE_MESSAGE_WARNING_INTERVAL = Duration.ofMinutes(1);

    private final SnapshotLoader snapshotLoader;
    private final String networkId;
    private final Clock clock;
    private final NetworkCopyReader reader;
    private volatile @Nullable Dispatcher natsDispatcher;

    // During failover the old and new dispatchers can overlap, so both lock the synchronizer.
    private final LoadSchedule loadSchedule;
    private @Nullable NetworkCopy networkCopy;
    private boolean snapshotRefused;
    private LoadReason nextLoadReason = LoadReason.START;
    private long interruptionCountBeforeLastLoad;

    private volatile @Nullable Long lastUnparsableMessageWarningAtNanos;
    private volatile @Nullable Connection natsConnection;

    public NetworkCopySynchronizer(OkHttpClient httpClient, String controllerUrl, String networkId, String networkSecret) {
        this(httpClient, controllerUrl, networkId, networkSecret, new SystemClock(), new Random(), REVISION_WAIT_LIMIT);
    }

    NetworkCopySynchronizer(OkHttpClient httpClient,
                            String controllerUrl,
                            String networkId,
                            String networkSecret,
                            Clock clock,
                            RandomGenerator random,
                            Duration revisionWaitLimit) {
        this.snapshotLoader = new SnapshotLoader(httpClient, controllerUrl, networkId, networkSecret);
        this.loadSchedule = new LoadSchedule(clock, random);
        this.networkId = networkId.toLowerCase(Locale.ROOT);
        this.clock = clock;
        this.reader = new NetworkCopyReader(clock, this, revisionWaitLimit);
    }

    @Override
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

    @Override
    public boolean isConnected() {
        Connection connection = natsConnection;
        return connection != null && connection.getStatus() == Connection.Status.CONNECTED;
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

    public ReadMode getReadMode() {
        return reader.canAnswerReads() ? ReadMode.LOCAL : ReadMode.HTTP;
    }

    public CompletableFuture<NetworkContents> getReadableContents() {
        NetworkContents contents = findReadableContents();
        if (contents == null) {
            return CompletableFuture.failedFuture(new CloudApiException(
                    CloudApiException.Reason.UNAVAILABLE, "The network copy is no longer available"));
        }
        return CompletableFuture.completedFuture(contents);
    }

    public @Nullable NetworkContents findReadableContents() {
        return reader.findReadableContents();
    }

    public void awaitEventRevision(@Nullable StateRevision revision) {
        if (revision != null) {
            reader.awaitRevision(revision);
        }
    }

    public void awaitWriteRevision(@Nullable StateRevision revision) {
        if (revision == null) {
            reader.requireSnapshotAfterWrite();
            return;
        }
        reader.awaitRevision(revision);
    }

    // Called at both ends of an interruption. A load during the outage can still miss batches.
    @Override
    public void onConnectionInterrupted() {
        reader.recordInterruption();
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
            discardCopy("the batch could not be parsed");
            scheduleReload(LoadReason.UNREADABLE);
        }
    }

    private void warnOfUnparsableMessage(String warning) {
        long nowNanos = clock.nanoTime();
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
        // A disconnect while waiting for the lock must still invalidate this pulse.
        long interruptionCount = reader.getInterruptionCount();
        applyPulse(pulse, new ConnectionAtArrival(interruptionCount, isConnected()));
    }

    private record ConnectionAtArrival(long interruptionCount, boolean connected) {
    }

    private synchronized void applyPulse(StatePulse pulse, ConnectionAtArrival arrival) {
        if (snapshotRefused) {
            return;
        }
        if (!isCopyOn(pulse.getCopyMode())) {
            discardCopy("the controller turned network copies off");
            nextLoadReason = LoadReason.START;
            return;
        }
        try {
            synchronizeCopy(pulse, arrival);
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

    private void synchronizeCopy(StatePulse pulse, ConnectionAtArrival arrival) throws SnapshotRefusedException {
        if (networkCopy == null) {
            loadMissingCopy(pulse, arrival);
            return;
        }

        LoadReason reason = findReloadReason(pulse, arrival.interruptionCount());
        if (reason != null) {
            replaceInvalidCopy(reason, pulse, arrival);
            return;
        }

        loadSchedule.recordAcceptedCopy();
        if (pulse.getRevision() == networkCopy.revision() && loadSchedule.isRefreshDue()) {
            refreshCopy(pulse, arrival);
            return;
        }
        publishMetrics(pulse, arrival);
    }

    private @Nullable LoadReason findReloadReason(StatePulse pulse, long interruptionCountAtStart) {
        if (pulse.getHistoryId() != networkCopy.historyId()) {
            return LoadReason.HISTORY;
        }
        LoadReason requiredSnapshot = reader.requiredSnapshotReason();
        if (requiredSnapshot != null) {
            return requiredSnapshot;
        }
        if (Long.compareUnsigned(pulse.getRevision(), networkCopy.revision()) > 0) {
            return LoadReason.GAP;
        }
        // NATS can deliver a queued pulse before its reconnect callback, even after losing batches.
        boolean interruptedSinceLoad = interruptionCountAtStart != interruptionCountBeforeLastLoad;
        if (interruptedSinceLoad || reader.wasDisconnectedDuringLastPulse()) {
            return LoadReason.INTERRUPTION;
        }
        // A snapshot can be ahead of the relay. Only compare checksums at the same revision.
        if (pulse.getRevision() != networkCopy.revision() || !pulse.hasChecksum()) {
            return null;
        }
        return pulse.getChecksum() == networkCopy.computeChecksum() ? null : LoadReason.CHECKSUM;
    }

    private void replaceInvalidCopy(LoadReason reason, StatePulse pulse, ConnectionAtArrival arrival)
            throws SnapshotRefusedException {
        if (reason == LoadReason.CHECKSUM) {
            warnOfChecksumMismatch(pulse);
        }
        discardCopy("the pulse requires a reload: " + reason.getHeaderValue());
        scheduleReload(reason);
        loadMissingCopy(pulse, arrival);
    }

    private void warnOfChecksumMismatch(StatePulse pulse) {
        LOGGER.warning("Network copy differs from the controller at revision " + Long.toUnsignedString(networkCopy.revision())
                + ": the controller's checksum is " + Long.toHexString(pulse.getChecksum())
                + ", the copy's " + Long.toHexString(networkCopy.computeChecksum()));
    }

    private void loadMissingCopy(StatePulse pulse, ConnectionAtArrival arrival) throws SnapshotRefusedException {
        if (loadSchedule.isWaitingToRetry()) {
            return;
        }
        try {
            loadAndPublishSnapshot(nextLoadReason, pulse, arrival);
        } catch (IOException | RuntimeException e) {
            reader.snapshotFailed();
            loadSchedule.recordFailedLoad();
            LOGGER.info("Network copy not loaded, reads go to the controller: " + e);
        }
    }

    private void refreshCopy(StatePulse pulse, ConnectionAtArrival arrival) throws SnapshotRefusedException {
        if (pulse.getCopyMode() == StateCopyMode.STATE_COPY_MODE_SYNC) {
            reader.withdrawContents();
        }
        try {
            loadAndPublishSnapshot(LoadReason.REFRESH, pulse, arrival);
        } catch (IOException | RuntimeException e) {
            reader.snapshotFailed();
            LOGGER.info("Network copy kept, its refresh failed: " + e);
            loadSchedule.scheduleNextRefresh();
            publishMetrics(pulse, arrival);
        }
    }

    private void loadAndPublishSnapshot(LoadReason reason, StatePulse pulse, ConnectionAtArrival arrival)
            throws IOException, SnapshotRefusedException {
        loadSchedule.pauseBeforeReload(reason);
        reader.beginSnapshot();
        NetworkCopy loadedCopy = snapshotLoader.loadCopy(reason);
        NetworkContents contents = loadedCopy.buildContents();
        loadSchedule.recordLoadedCopy(reason);
        networkCopy = loadedCopy;
        interruptionCountBeforeLastLoad = arrival.interruptionCount();
        reader.publishSnapshot(contents, handledPulse(pulse, arrival));
    }

    private void publishMetrics(StatePulse pulse, ConnectionAtArrival arrival) {
        networkCopy = networkCopy.withMetrics(pulse.getMetricsList());
        NetworkContents contents = networkCopy.buildContents();
        reader.publishMetrics(contents, handledPulse(pulse, arrival));
    }

    private HandledPulse handledPulse(StatePulse pulse, ConnectionAtArrival arrival) {
        boolean connectedAtBothEnds = arrival.connected() && isConnected();
        return new HandledPulse(clock.nanoTime(), arrival.interruptionCount(), connectedAtBothEnds, pulse.getCopyMode());
    }

    synchronized void handleBatch(StateBatch batch) {
        if (networkCopy == null) {
            return;
        }
        if (batch.getHistoryId() != networkCopy.historyId()) {
            discardCopy("the batch belongs to another history");
            scheduleReload(LoadReason.HISTORY);
            return;
        }
        if (Long.compareUnsigned(batch.getBaseRevision(), networkCopy.revision()) > 0) {
            discardCopy("the batch starts after the copy's revision");
            scheduleReload(LoadReason.GAP);
            return;
        }
        if (Long.compareUnsigned(batch.getRevision(), networkCopy.revision()) <= 0) {
            return;
        }
        try {
            networkCopy = networkCopy.withBatch(batch);
            reader.publishBatch(networkCopy.buildContents());
        } catch (RuntimeException e) {
            discardCopy("the batch could not be read: " + e);
            scheduleReload(LoadReason.UNREADABLE);
        }
    }

    private static boolean isCopyOn(StateCopyMode copyMode) {
        return copyMode == StateCopyMode.STATE_COPY_MODE_SYNC || copyMode == StateCopyMode.STATE_COPY_MODE_ANSWER;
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
        reader.withdrawContents();
    }
}
