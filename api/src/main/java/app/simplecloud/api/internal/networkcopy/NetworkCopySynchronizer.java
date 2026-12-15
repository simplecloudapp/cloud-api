package app.simplecloud.api.internal.networkcopy;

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
import java.util.logging.Logger;
import java.util.random.RandomGenerator;

public final class NetworkCopySynchronizer implements NatsSubscriber, ConnectionStatus {
    static final Duration REVISION_WAIT_LIMIT = Duration.ofSeconds(3);
    private static final Logger LOGGER = Logger.getLogger(NetworkCopySynchronizer.class.getName());
    private static final Duration UNPARSABLE_MESSAGE_WARNING_INTERVAL = Duration.ofMinutes(1);

    private final SnapshotLoader snapshotLoader;
    private final String networkId;
    private final NetworkCopyClock clock;
    private final NetworkCopyReader reader;
    private final ThreadLocal<NetworkContents> selectedCopy = new ThreadLocal<>();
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
        this(httpClient, controllerUrl, networkId, networkSecret, new NetworkCopyClock(), new Random(), REVISION_WAIT_LIMIT);
    }

    NetworkCopySynchronizer(OkHttpClient httpClient,
                            String controllerUrl,
                            String networkId,
                            String networkSecret,
                            NetworkCopyClock clock,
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

    // Selection and lookup run on the calling thread. A disconnect between them must not change this read.
    public ReadMode prepareRead() {
        NetworkContents copy = findReadableContents();
        if (copy == null) {
            return ReadMode.HTTP;
        }
        selectedCopy.set(copy);
        return ReadMode.LOCAL;
    }

    public NetworkContents takeSelectedCopy() {
        NetworkContents copy = selectedCopy.get();
        selectedCopy.remove();
        if (copy == null) {
            throw new IllegalStateException("No local read was prepared on this thread");
        }
        return copy;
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
            discardCopy("a change message could not be parsed");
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
        // Read the counter before the connection status and before waiting for the lock.
        // Otherwise a disconnect while waiting could look like an uninterrupted pulse.
        long interruptionCountAtStart = reader.getInterruptionCount();
        boolean connectedAtStart = isConnected();
        applyPulseUnderLock(pulse, interruptionCountAtStart, connectedAtStart);
    }

    private synchronized void applyPulseUnderLock(StatePulse pulse, long interruptionCountAtStart, boolean connectedAtStart) {
        if (snapshotRefused) {
            return;
        }
        if (!isCopyOn(pulse.getCopyMode())) {
            discardCopy("the controller turned network copies off");
            nextLoadReason = LoadReason.START;
            return;
        }
        try {
            NetworkContents snapshot = loadSnapshotIfNeeded(pulse, interruptionCountAtStart);
            if (snapshot != null) {
                HandledPulse handled = finishPulse(pulse, interruptionCountAtStart, connectedAtStart);
                reader.publishSnapshot(snapshot, handled);
            } else if (networkCopy != null) {
                NetworkContents updated = updateMetrics(pulse);
                HandledPulse handled = finishPulse(pulse, interruptionCountAtStart, connectedAtStart);
                reader.publishMetrics(updated, handled);
            }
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

    private HandledPulse finishPulse(StatePulse pulse, long interruptionCountAtStart, boolean connectedAtStart) {
        boolean connectedAtBothEnds = connectedAtStart && isConnected();
        return new HandledPulse(clock.nanoTime(), interruptionCountAtStart, connectedAtBothEnds, pulse.getCopyMode());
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
            reader.publishBatch(networkCopy.buildContents());
        } catch (RuntimeException e) {
            discardCopy("a change message could not be read: " + e);
            scheduleReload(LoadReason.UNREADABLE);
        }
    }

    private @Nullable NetworkContents loadSnapshotIfNeeded(StatePulse pulse, long interruptionCountAtStart)
            throws SnapshotRefusedException {
        if (networkCopy == null) {
            return loadMissingCopy(interruptionCountAtStart);
        }

        LoadReason reason = findRequiredReload(pulse, interruptionCountAtStart);
        if (reason != null) {
            // Stop serving suspect data before the HTTP request starts.
            discardCopy("a pulse called for a load, reason " + reason.getHeaderValue());
            scheduleReload(reason);
            return loadMissingCopy(interruptionCountAtStart);
        }

        loadSchedule.recordAcceptedCopy();
        if (pulse.getRevision() == networkCopy.revision() && loadSchedule.isRefreshDue()) {
            return refreshOrKeepCopy(pulse, interruptionCountAtStart);
        }
        return null;
    }

    private @Nullable LoadReason findRequiredReload(StatePulse pulse, long interruptionCountAtStart) {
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

    private @Nullable NetworkContents refreshOrKeepCopy(StatePulse pulse, long interruptionCountAtStart)
            throws SnapshotRefusedException {
        if (pulse.getCopyMode() == StateCopyMode.STATE_COPY_MODE_SYNC) {
            reader.withdrawContents();
        }
        try {
            return loadSnapshot(LoadReason.REFRESH, interruptionCountAtStart);
        } catch (IOException | RuntimeException e) {
            reader.snapshotFailed();
            LOGGER.info("Network copy kept, its refresh failed: " + e);
            loadSchedule.scheduleNextRefresh();
            return null;
        }
    }

    private @Nullable NetworkContents loadMissingCopy(long interruptionCountAtStart)
            throws SnapshotRefusedException {
        if (loadSchedule.isWaitingToRetry()) {
            return null;
        }
        try {
            return loadSnapshot(nextLoadReason, interruptionCountAtStart);
        } catch (IOException | RuntimeException e) {
            reader.snapshotFailed();
            loadSchedule.recordFailedLoad();
            LOGGER.info("Network copy not loaded, reads go to the controller: " + e);
            return null;
        }
    }

    private NetworkContents loadSnapshot(LoadReason reason, long interruptionCountAtStart) throws IOException, SnapshotRefusedException {
        loadSchedule.pauseBeforeReload(reason);
        reader.beginSnapshot();
        NetworkCopy loadedCopy = snapshotLoader.loadCopy(reason);
        NetworkContents contents = loadedCopy.buildContents();
        loadSchedule.recordLoadedCopy(reason);
        networkCopy = loadedCopy;
        interruptionCountBeforeLastLoad = interruptionCountAtStart;
        return contents;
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
