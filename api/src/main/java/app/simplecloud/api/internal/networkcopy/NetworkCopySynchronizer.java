package app.simplecloud.api.internal.networkcopy;

import app.simplecloud.api.internal.connection.ConnectionStatus;
import app.simplecloud.api.internal.networkcopy.SnapshotLoader.SnapshotRefusedException;
import build.buf.gen.simplecloud.controller.v2.StateBatch;
import build.buf.gen.simplecloud.controller.v2.StateCopyMode;
import build.buf.gen.simplecloud.controller.v2.StatePulse;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.util.Random;
import java.util.logging.Logger;
import java.util.random.RandomGenerator;

// During failover the old and new dispatchers can overlap, so both lock the synchronizer.
public final class NetworkCopySynchronizer {
    private static final Logger LOGGER = Logger.getLogger(NetworkCopySynchronizer.class.getName());

    private final SnapshotLoader snapshotLoader;
    private final ConnectionStatus connectionStatus;
    private final Clock clock;
    private final NetworkCopy networkCopy;
    private final SnapshotLoadPolicy loadPolicy;

    private boolean receivedPulse;
    private boolean snapshotRefused;
    private LoadReason nextLoadReason = LoadReason.START;

    public NetworkCopySynchronizer(NetworkCopy networkCopy,
                                   SnapshotLoader snapshotLoader,
                                   ConnectionStatus connectionStatus) {
        this(networkCopy, snapshotLoader, connectionStatus, new SystemClock(), new Random());
    }

    NetworkCopySynchronizer(NetworkCopy networkCopy,
                            SnapshotLoader snapshotLoader,
                            ConnectionStatus connectionStatus,
                            Clock clock,
                            RandomGenerator random) {
        this.networkCopy = networkCopy;
        this.snapshotLoader = snapshotLoader;
        this.connectionStatus = connectionStatus;
        this.clock = clock;
        this.loadPolicy = new SnapshotLoadPolicy(clock, random);
    }

    void onSubscribed() {
        networkCopy.deferFirstReads();
    }

    void finishStartup() {
        networkCopy.releaseFirstReads();
    }

    void onConnectionChanged() {
        networkCopy.recordConnectionChange();
    }

    synchronized void handleBatch(StateBatch batch) {
        IndexedNetworkState current = networkCopy.stateForUpdate();
        if (current == null) {
            return;
        }
        if (batch.getHistoryId() != current.historyId()) {
            discardCopyForReload(LoadReason.HISTORY, "the batch belongs to another history");
            return;
        }
        if (!current.coversRevision(batch.getBaseRevision())) {
            discardCopyForReload(LoadReason.GAP, "the batch starts after the copy's revision");
            return;
        }
        if (current.coversRevision(batch.getRevision())) {
            return;
        }
        try {
            IndexedNetworkState updated = current.withBatch(batch);
            NetworkContents contents = new NetworkContents(updated);
            networkCopy.publishBatch(contents);
        } catch (RuntimeException e) {
            discardCopyForReload(LoadReason.UNREADABLE, "the batch could not be read: " + e);
        }
    }

    synchronized void discardCopyAfterUnparsableBatch() {
        if (networkCopy.hasContents()) {
            discardCopyForReload(LoadReason.UNREADABLE, "the batch could not be parsed");
        }
    }

    synchronized void loadInitialState() {
        if (receivedPulse) {
            return;
        }
        try {
            ConnectionAtStart connectionAtStart = captureConnectionState();
            tryLoadMissingCopy(connectionAtStart);
        } catch (SnapshotRefusedException e) {
            stopLoadingAfterRefusal();
        }
    }

    private ConnectionAtStart captureConnectionState() {
        long connectionChangeCount = networkCopy.getConnectionChangeCount();
        return new ConnectionAtStart(connectionChangeCount, connectionStatus.isConnected());
    }

    void handlePulse(StatePulse pulse) {
        // A disconnect while waiting for the lock must still invalidate this pulse.
        ConnectionAtStart connectionAtStart = captureConnectionState();
        applyPulse(pulse, connectionAtStart);
    }

    private record ConnectionAtStart(long changeCount, boolean connected) {
    }

    private synchronized void applyPulse(StatePulse pulse, ConnectionAtStart connectionAtStart) {
        receivedPulse = true;
        if (snapshotRefused) {
            return;
        }
        if (!isCopyOn(pulse.getCopyMode())) {
            discardCopyWhileOff();
            return;
        }
        try {
            synchronizeCopy(pulse, connectionAtStart);
        } catch (SnapshotRefusedException e) {
            stopLoadingAfterRefusal();
        } catch (RuntimeException e) {
            loadPolicy.increaseRetryDelay();
            discardCopy("the network copy or the pulse could not be read: " + e);
            nextLoadReason = LoadReason.UNREADABLE;
        }
    }

    private void synchronizeCopy(StatePulse pulse, ConnectionAtStart connectionAtStart) throws SnapshotRefusedException {
        IndexedNetworkState current = networkCopy.stateForUpdate();
        if (current == null) {
            tryLoadMissingCopy(connectionAtStart);
            return;
        }

        LoadReason reason = findReloadReason(current, pulse, connectionAtStart.changeCount());
        if (reason != null) {
            discardInvalidCopy(current, pulse, reason);
            tryLoadMissingCopy(connectionAtStart);
            return;
        }

        loadPolicy.recordCopyAcceptedByPulse();
        if (shouldRefreshCopy(current, pulse)) {
            refreshCopy(current, pulse, connectionAtStart);
            return;
        }
        confirmCopyAndUpdateMetrics(current, pulse, connectionAtStart);
    }

    private boolean shouldRefreshCopy(IndexedNetworkState current, StatePulse pulse) {
        if (pulse.getRevision() != current.revision()) {
            return false;
        }
        return loadPolicy.isRefreshDue();
    }

    private @Nullable LoadReason findReloadReason(IndexedNetworkState current,
                                                   StatePulse pulse,
                                                   long connectionChangeCountAtStart) {
        if (pulse.getHistoryId() != current.historyId()) {
            return LoadReason.HISTORY;
        }
        LoadReason requiredSnapshot = networkCopy.requiredSnapshotReason();
        if (requiredSnapshot != null) {
            return requiredSnapshot;
        }
        if (!current.coversRevision(pulse.getRevision())) {
            return LoadReason.GAP;
        }
        if (networkCopy.needsReloadAfterInterruption(connectionChangeCountAtStart)) {
            return LoadReason.INTERRUPTION;
        }
        if (hasChecksumMismatch(current, pulse)) {
            return LoadReason.CHECKSUM;
        }
        return null;
    }

    private boolean hasChecksumMismatch(IndexedNetworkState current, StatePulse pulse) {
        if (!pulse.hasChecksum()) {
            return false;
        }
        // A snapshot can be ahead of the relay.
        if (pulse.getRevision() != current.revision()) {
            return false;
        }
        long localChecksum = current.computeChecksum();
        return localChecksum != pulse.getChecksum();
    }

    private void discardInvalidCopy(IndexedNetworkState current, StatePulse pulse, LoadReason reason) {
        if (reason == LoadReason.CHECKSUM) {
            warnOfChecksumMismatch(current, pulse);
        }
        discardCopyForReload(reason, "the pulse requires a reload: " + reason.getHeaderValue());
    }

    private void warnOfChecksumMismatch(IndexedNetworkState current, StatePulse pulse) {
        LOGGER.warning("Network copy differs from the controller at revision " + Long.toUnsignedString(current.revision())
                + ": the controller's checksum is " + Long.toHexString(pulse.getChecksum())
                + ", the copy's " + Long.toHexString(current.computeChecksum()));
    }

    private void tryLoadMissingCopy(ConnectionAtStart connectionAtStart) throws SnapshotRefusedException {
        if (loadPolicy.isWaitingToRetry()) {
            return;
        }
        try {
            loadAndPublishSnapshot(nextLoadReason, connectionAtStart);
        } catch (IOException | RuntimeException e) {
            recordFailedLoad(e);
        }
    }

    private void stopLoadingAfterRefusal() {
        snapshotRefused = true;
        discardCopy("the controller refuses the network state to this credential");
        LOGGER.warning("The controller refused the snapshot for this credential. This client will keep reading over HTTP.");
    }

    private void recordFailedLoad(Exception failure) {
        networkCopy.snapshotFailed();
        loadPolicy.increaseRetryDelay();
        LOGGER.info("Network copy not loaded, reads go to the controller: " + failure);
    }

    private void refreshCopy(IndexedNetworkState current, StatePulse pulse, ConnectionAtStart connectionAtStart)
            throws SnapshotRefusedException {
        if (pulse.getCopyMode() == StateCopyMode.STATE_COPY_MODE_SYNC) {
            networkCopy.suspendLocalReads();
        }
        try {
            loadAndPublishSnapshot(LoadReason.REFRESH, connectionAtStart);
        } catch (IOException | RuntimeException e) {
            networkCopy.snapshotFailed();
            LOGGER.info("Network copy kept, its refresh failed: " + e);
            loadPolicy.scheduleNextRefresh();
            confirmCopyAndUpdateMetrics(current, pulse, connectionAtStart);
        }
    }

    private void loadAndPublishSnapshot(LoadReason reason, ConnectionAtStart connectionAtStart)
            throws IOException, SnapshotRefusedException {
        loadPolicy.pauseBeforeLoad(reason);
        networkCopy.beginSnapshot();
        SnapshotLoader.Snapshot snapshot = snapshotLoader.loadIfEnabled(reason);
        if (snapshot == null) {
            discardCopyWhileOff();
            return;
        }
        NetworkContents contents = new NetworkContents(snapshot.state());
        loadPolicy.recordSnapshotLoaded(reason);
        CopyConfirmation confirmation = createConfirmation(snapshot.mode(), connectionAtStart);
        networkCopy.publishSnapshot(contents, confirmation);
    }

    private void discardCopyWhileOff() {
        discardCopy("the controller turned network copies off");
        nextLoadReason = LoadReason.START;
    }

    private void confirmCopyAndUpdateMetrics(IndexedNetworkState current,
                                             StatePulse pulse,
                                             ConnectionAtStart connectionAtStart) {
        IndexedNetworkState updated = current.withMetrics(pulse.getMetricsList());
        NetworkContents contents = new NetworkContents(updated);
        CopyConfirmation confirmation = createConfirmation(pulse.getCopyMode(), connectionAtStart);
        networkCopy.publishConfirmedContents(contents, confirmation);
    }

    private CopyConfirmation createConfirmation(StateCopyMode mode, ConnectionAtStart connectionAtStart) {
        boolean connectedAtStartAndEnd = connectionAtStart.connected() && connectionStatus.isConnected();
        return new CopyConfirmation(clock.nanoTime(), connectionAtStart.changeCount(), connectedAtStartAndEnd, mode);
    }

    private static boolean isCopyOn(StateCopyMode copyMode) {
        return copyMode == StateCopyMode.STATE_COPY_MODE_SYNC || copyMode == StateCopyMode.STATE_COPY_MODE_ANSWER;
    }

    private void discardCopyForReload(LoadReason reason, String cause) {
        discardCopy(cause);
        nextLoadReason = reason;
        loadPolicy.recordCopyDiscarded(reason);
    }

    private void discardCopy(String cause) {
        if (networkCopy.hasContents()) {
            LOGGER.info("Network copy dropped, reads go to the controller: " + cause);
        }
        networkCopy.withdrawContents();
    }
}
