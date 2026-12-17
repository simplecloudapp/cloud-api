package app.simplecloud.api.internal.networkcopy;

import app.simplecloud.api.internal.connection.ConnectionStatus;
import app.simplecloud.api.internal.networkcopy.SnapshotLoader.SnapshotRefusedException;
import build.buf.gen.simplecloud.controller.v2.StateBatch;
import build.buf.gen.simplecloud.controller.v2.StateCopyMode;
import build.buf.gen.simplecloud.controller.v2.StatePulse;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.time.Duration;
import java.util.Random;
import java.util.logging.Logger;
import java.util.random.RandomGenerator;

public final class NetworkCopySynchronizer {
    private static final Logger LOGGER = Logger.getLogger(NetworkCopySynchronizer.class.getName());

    private final SnapshotLoader snapshotLoader;
    private final ConnectionStatus connectionStatus;
    private final Clock clock;
    private final NetworkCopyReader reader;
    private final LoadSchedule loadSchedule;

    // During failover the old and new dispatchers can overlap, so both lock the synchronizer.
    private @Nullable NetworkCopy networkCopy;
    private boolean snapshotRefused;
    private LoadReason nextLoadReason = LoadReason.START;

    public NetworkCopySynchronizer(SnapshotLoader snapshotLoader, ConnectionStatus connectionStatus) {
        this(snapshotLoader, connectionStatus, new SystemClock(), new Random(), NetworkCopyReader.REVISION_WAIT_LIMIT);
    }

    NetworkCopySynchronizer(SnapshotLoader snapshotLoader,
                            ConnectionStatus connectionStatus,
                            Clock clock,
                            RandomGenerator random,
                            Duration revisionWaitLimit) {
        this.snapshotLoader = snapshotLoader;
        this.connectionStatus = connectionStatus;
        this.clock = clock;
        this.reader = new NetworkCopyReader(clock, connectionStatus, revisionWaitLimit);
        this.loadSchedule = new LoadSchedule(clock, random);
    }

    public NetworkCopyReader getReader() {
        return reader;
    }

    // Called at both ends of an interruption. A load during the outage can still miss batches.
    void onConnectionInterrupted() {
        reader.recordInterruption();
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
        if (!networkCopy.coversRevision(batch.getBaseRevision())) {
            discardCopy("the batch starts after the copy's revision");
            scheduleReload(LoadReason.GAP);
            return;
        }
        if (networkCopy.coversRevision(batch.getRevision())) {
            return;
        }
        try {
            networkCopy = networkCopy.withBatch(batch);
            NetworkContents contents = networkCopy.buildContents();
            reader.publishBatch(contents);
        } catch (RuntimeException e) {
            discardCopy("the batch could not be read: " + e);
            scheduleReload(LoadReason.UNREADABLE);
        }
    }

    synchronized void discardCopyAfterUnparsableBatch() {
        if (networkCopy != null) {
            discardCopy("the batch could not be parsed");
            scheduleReload(LoadReason.UNREADABLE);
        }
    }

    void handlePulse(StatePulse pulse) {
        // A disconnect while waiting for the lock must still invalidate this pulse.
        long interruptionCount = reader.getInterruptionCount();
        var arrival = new ConnectionAtArrival(interruptionCount, connectionStatus.isConnected());
        applyPulse(pulse, arrival);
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
        if (shouldRefreshCopy(pulse)) {
            refreshCopy(pulse, arrival);
            return;
        }
        publishMetrics(pulse, arrival);
    }

    private boolean shouldRefreshCopy(StatePulse pulse) {
        if (pulse.getRevision() != networkCopy.revision()) {
            return false;
        }
        return loadSchedule.isRefreshDue();
    }

    private @Nullable LoadReason findReloadReason(StatePulse pulse, long interruptionCountAtStart) {
        if (pulse.getHistoryId() != networkCopy.historyId()) {
            return LoadReason.HISTORY;
        }
        LoadReason requiredSnapshot = reader.requiredSnapshotReason();
        if (requiredSnapshot != null) {
            return requiredSnapshot;
        }
        if (!networkCopy.coversRevision(pulse.getRevision())) {
            return LoadReason.GAP;
        }
        if (reader.needsReloadAfterInterruption(interruptionCountAtStart)) {
            return LoadReason.INTERRUPTION;
        }
        if (hasChecksumMismatch(pulse)) {
            return LoadReason.CHECKSUM;
        }
        return null;
    }

    private boolean hasChecksumMismatch(StatePulse pulse) {
        if (!pulse.hasChecksum()) {
            return false;
        }
        // A snapshot can be ahead of the relay.
        if (pulse.getRevision() != networkCopy.revision()) {
            return false;
        }
        long localChecksum = networkCopy.computeChecksum();
        return localChecksum != pulse.getChecksum();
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
        HandledPulse handled = finishPulse(pulse, arrival);
        reader.publishSnapshot(contents, handled);
    }

    private void publishMetrics(StatePulse pulse, ConnectionAtArrival arrival) {
        networkCopy = networkCopy.withMetrics(pulse.getMetricsList());
        NetworkContents contents = networkCopy.buildContents();
        HandledPulse handled = finishPulse(pulse, arrival);
        reader.publishMetrics(contents, handled);
    }

    private HandledPulse finishPulse(StatePulse pulse, ConnectionAtArrival arrival) {
        boolean connectedAtBothEnds = arrival.connected() && connectionStatus.isConnected();
        return new HandledPulse(clock.nanoTime(), arrival.interruptionCount(), connectedAtBothEnds, pulse.getCopyMode());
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
