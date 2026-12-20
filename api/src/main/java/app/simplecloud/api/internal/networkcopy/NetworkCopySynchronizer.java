package app.simplecloud.api.internal.networkcopy;

import app.simplecloud.api.internal.networkcopy.NetworkSnapshotLoader.SnapshotRefusedException;
import build.buf.gen.simplecloud.controller.v2.StateBatch;
import build.buf.gen.simplecloud.controller.v2.StateCopyMode;
import build.buf.gen.simplecloud.controller.v2.StatePulse;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.util.logging.Logger;

// During failover the old and new dispatchers can overlap, so both lock the synchronizer.
public final class NetworkCopySynchronizer {
    private static final Logger LOGGER = Logger.getLogger(NetworkCopySynchronizer.class.getName());

    private final NetworkSnapshotLoader snapshotLoader;
    private final NetworkCopy networkCopy;
    private final SnapshotLoadPolicy loadPolicy;

    private boolean receivedPulse;
    private boolean snapshotRefused;
    private LoadReason nextLoadReason = LoadReason.START;

    public NetworkCopySynchronizer(NetworkCopy networkCopy, NetworkSnapshotLoader snapshotLoader) {
        this(networkCopy, snapshotLoader, new SnapshotLoadPolicy());
    }

    NetworkCopySynchronizer(
            NetworkCopy networkCopy,
            NetworkSnapshotLoader snapshotLoader,
            SnapshotLoadPolicy loadPolicy
    ) {
        this.networkCopy = networkCopy;
        this.snapshotLoader = snapshotLoader;
        this.loadPolicy = loadPolicy;
    }

    synchronized void handleBatch(StateBatch batch) {
        IndexedNetworkState current = networkCopy.stateForUpdate();
        if (current == null) {
            return;
        }
        StateRevision copyRevision = current.revision();
        StateRevision batchRevision = new StateRevision(batch.getHistoryId(), batch.getRevision());
        if (!copyRevision.isSameHistory(batchRevision)) {
            discardCopyForReload(LoadReason.HISTORY, "the batch belongs to another history");
            return;
        }
        StateRevision baseRevision = new StateRevision(batch.getHistoryId(), batch.getBaseRevision());
        if (baseRevision.isAfter(copyRevision)) {
            discardCopyForReload(LoadReason.GAP, "the batch starts after the copy's revision");
            return;
        }
        if (copyRevision.includes(batchRevision)) {
            return;
        }
        try {
            IndexedNetworkState updated = current.withBatch(batch);
            NetworkContents contents = new NetworkContents(updated);
            networkCopy.publishContents(contents);
        } catch (RuntimeException e) {
            discardCopyForReload(LoadReason.UNREADABLE, "the batch could not be read: " + e);
        }
    }

    synchronized void handleMalformedBatch() {
        if (networkCopy.hasContents()) {
            discardCopyForReload(LoadReason.UNREADABLE, "the batch could not be parsed");
        }
    }

    synchronized void loadInitialState() {
        if (receivedPulse) {
            return;
        }
        NetworkCopy.Update update = networkCopy.beginUpdate();
        SyncAttempt attempt = new SyncAttempt(update);
        try {
            attempt.tryLoadMissingCopy();
        } catch (SnapshotRefusedException e) {
            stopLoadingAfterRefusal();
        }
    }

    void handlePulse(StatePulse pulse) {
        // A disconnect while waiting for the lock must still invalidate this pulse.
        NetworkCopy.Update update = networkCopy.beginUpdate();
        synchronized (this) {
            SyncAttempt attempt = new SyncAttempt(update);
            attempt.applyPulse(pulse);
        }
    }

    private final class SyncAttempt {
        private final NetworkCopy.Update update;

        private SyncAttempt(NetworkCopy.Update update) {
            this.update = update;
        }

        void applyPulse(StatePulse pulse) {
            receivedPulse = true;
            if (snapshotRefused) {
                return;
            }
            if (!isCopyOn(pulse.getCopyMode())) {
                discardCopyWhileOff();
                return;
            }
            try {
                synchronizeCopy(pulse);
            } catch (SnapshotRefusedException e) {
                stopLoadingAfterRefusal();
            } catch (RuntimeException e) {
                loadPolicy.increaseRetryDelay();
                discardCopy("the network copy or the pulse could not be read: " + e);
                nextLoadReason = LoadReason.UNREADABLE;
            }
        }

        private void synchronizeCopy(StatePulse pulse) throws SnapshotRefusedException {
            IndexedNetworkState current = networkCopy.stateForUpdate();
            if (current == null) {
                tryLoadMissingCopy();
                return;
            }

            LoadReason reason = findReloadReason(current, pulse);
            if (reason != null) {
                discardInvalidCopy(current, pulse, reason);
                tryLoadMissingCopy();
                return;
            }

            loadPolicy.recordCopyAcceptedByPulse();
            if (shouldRefreshCopy(current, pulse)) {
                refreshCopy(current, pulse);
                return;
            }
            confirmCopyAndUpdateMetrics(current, pulse);
        }

        private @Nullable LoadReason findReloadReason(IndexedNetworkState current, StatePulse pulse) {
            StateRevision copyRevision = current.revision();
            StateRevision pulseRevision = revisionOf(pulse);
            if (!copyRevision.isSameHistory(pulseRevision)) {
                return LoadReason.HISTORY;
            }
            LoadReason requiredSnapshot = networkCopy.requiredSnapshotReason();
            if (requiredSnapshot != null) {
                return requiredSnapshot;
            }
            if (pulseRevision.isAfter(copyRevision)) {
                return LoadReason.GAP;
            }
            if (update.needsReloadAfterInterruption()) {
                return LoadReason.INTERRUPTION;
            }
            if (copyRevision.isAfter(pulseRevision)) {
                return null;
            }
            if (hasChecksumMismatch(current, pulse)) {
                return LoadReason.CHECKSUM;
            }
            return null;
        }

        void tryLoadMissingCopy() throws SnapshotRefusedException {
            if (loadPolicy.isWaitingToRetry()) {
                return;
            }
            try {
                loadAndPublishSnapshot(nextLoadReason);
            } catch (IOException | RuntimeException e) {
                recordFailedLoad(e);
            }
        }

        private void refreshCopy(IndexedNetworkState current, StatePulse pulse) throws SnapshotRefusedException {
            if (pulse.getCopyMode() == StateCopyMode.STATE_COPY_MODE_SYNC) {
                networkCopy.suspendLocalReads();
            }
            try {
                loadAndPublishSnapshot(LoadReason.REFRESH);
            } catch (IOException | RuntimeException e) {
                networkCopy.snapshotFailed();
                LOGGER.info("Network copy kept, its refresh failed: " + e);
                loadPolicy.scheduleNextRefresh();
                confirmCopyAndUpdateMetrics(current, pulse);
            }
        }

        private void loadAndPublishSnapshot(LoadReason reason) throws IOException, SnapshotRefusedException {
            loadPolicy.pauseBeforeLoad(reason);
            networkCopy.beginSnapshot();
            NetworkSnapshotLoader.Snapshot snapshot = snapshotLoader.loadIfEnabled(reason);
            if (snapshot == null) {
                discardCopyWhileOff();
                return;
            }
            NetworkContents contents = new NetworkContents(snapshot.state());
            loadPolicy.recordSnapshotLoaded(reason);
            update.publishSnapshot(contents, snapshot.mode());
        }

        private void confirmCopyAndUpdateMetrics(IndexedNetworkState current, StatePulse pulse) {
            IndexedNetworkState updated = current.withMetrics(pulse.getMetricsList());
            NetworkContents contents = new NetworkContents(updated);
            update.publishConfirmedContents(contents, pulse.getCopyMode());
        }
    }

    private static StateRevision revisionOf(StatePulse pulse) {
        return new StateRevision(pulse.getHistoryId(), pulse.getRevision());
    }

    private boolean shouldRefreshCopy(IndexedNetworkState current, StatePulse pulse) {
        StateRevision pulseRevision = revisionOf(pulse);
        if (!current.revision().equals(pulseRevision)) {
            return false;
        }
        return loadPolicy.isRefreshDue();
    }

    private boolean hasChecksumMismatch(IndexedNetworkState current, StatePulse pulse) {
        if (!pulse.hasChecksum()) {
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
        String revision = Long.toUnsignedString(current.revision().number());
        LOGGER.warning("Network copy differs from the controller at revision " + revision
                + ": the controller's checksum is " + Long.toHexString(pulse.getChecksum())
                + ", the copy's " + Long.toHexString(current.computeChecksum()));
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

    private void discardCopyWhileOff() {
        discardCopy("the controller turned network copies off");
        nextLoadReason = LoadReason.START;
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
