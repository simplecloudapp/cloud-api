package app.simplecloud.api.internal.networkcopy;

import org.jetbrains.annotations.Nullable;

import java.util.Objects;

// All access is under the network copy's lock.
final class NetworkRevisions {
    private @Nullable Long currentHistoryId;
    private @Nullable Long previousHistoryId;
    private PendingChanges missing = new PendingChanges();
    private @Nullable PendingChanges receivedDuringLoad;

    boolean hasMissingChanges() {
        return missing.blocksReads();
    }

    boolean belongsToPreviousHistory(StateRevision revision) {
        return previousHistoryId != null && revision.historyId() == previousHistoryId;
    }

    void recordMissingRevision(StateRevision revision) {
        missing.requireRevision(revision);
        if (receivedDuringLoad != null) {
            receivedDuringLoad.requireRevision(revision);
        }
    }

    void recordWriteWithoutRevision() {
        missing.requireSnapshotAfterWrite();
        if (receivedDuringLoad != null) {
            receivedDuringLoad.requireSnapshotAfterWrite();
        }
    }

    @Nullable LoadReason requiredSnapshotReason(@Nullable NetworkContents contents) {
        return missing.findSnapshotReason(contents);
    }

    void beginSnapshot() {
        receivedDuringLoad = new PendingChanges();
    }

    void cancelSnapshot() {
        receivedDuringLoad = null;
    }

    void acceptSnapshot(long historyId) {
        keepOnlyChangesReportedDuringLoad();
        switchToHistory(historyId);
    }

    private void keepOnlyChangesReportedDuringLoad() {
        // The primary guarantees coverage only for changes known before the request.
        missing = Objects.requireNonNull(receivedDuringLoad, "No snapshot in progress");
        receivedDuringLoad = null;
    }

    private void switchToHistory(long historyId) {
        if (currentHistoryId != null && currentHistoryId != historyId) {
            previousHistoryId = currentHistoryId;
            missing.discardRevisionFrom(previousHistoryId);
        }
        currentHistoryId = historyId;
    }

    void clearChangesIncludedIn(NetworkContents contents) {
        missing.clearRevisionIfIncludedIn(contents);
    }

    private static final class PendingChanges {
        private @Nullable StateRevision missingRevision;
        private @Nullable LoadReason snapshotReason;

        boolean blocksReads() {
            return missingRevision != null || snapshotReason != null;
        }

        void requireRevision(StateRevision revision) {
            if (missingRevision == null) {
                missingRevision = revision;
                return;
            }
            if (missingRevision.historyId() != revision.historyId()) {
                snapshotReason = LoadReason.HISTORY;
                return;
            }
            if (Long.compareUnsigned(revision.revision(), missingRevision.revision()) > 0) {
                missingRevision = revision;
            }
        }

        void requireSnapshotAfterWrite() {
            snapshotReason = LoadReason.WRITE_WITHOUT_REVISION;
        }

        @Nullable LoadReason findSnapshotReason(@Nullable NetworkContents contents) {
            if (missingRevision == null) {
                return snapshotReason;
            }
            if (contents != null && missingRevision.historyId() != contents.historyId()) {
                return LoadReason.HISTORY;
            }
            return snapshotReason;
        }

        void discardRevisionFrom(long historyId) {
            if (missingRevision != null && missingRevision.historyId() == historyId) {
                missingRevision = null;
            }
        }

        void clearRevisionIfIncludedIn(NetworkContents contents) {
            if (missingRevision != null && contents.includes(missingRevision)) {
                missingRevision = null;
            }
        }
    }
}
