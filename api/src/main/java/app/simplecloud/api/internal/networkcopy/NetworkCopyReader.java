package app.simplecloud.api.internal.networkcopy;

import app.simplecloud.api.internal.connection.ConnectionStatus;
import org.jetbrains.annotations.Nullable;

import java.time.Duration;
import java.util.Objects;
import java.util.concurrent.TimeUnit;

// Snapshot requests and batch processing run outside this lock. Plugin reads never wait for HTTP.
final class NetworkCopyReader {
    private final Clock clock;
    private final ConnectionStatus connectionStatus;
    private final Duration waitLimit;

    private @Nullable NetworkContents contents;
    private @Nullable HandledPulse lastPulse;
    private long interruptionCount;
    private @Nullable Long currentHistoryId;
    private @Nullable Long previousHistoryId;
    private PendingChanges pendingChanges = new PendingChanges();
    private @Nullable PendingChanges changesDuringSnapshot;

    NetworkCopyReader(Clock clock, ConnectionStatus connectionStatus, Duration waitLimit) {
        this.clock = clock;
        this.connectionStatus = connectionStatus;
        this.waitLimit = waitLimit;
    }

    synchronized boolean canAnswerReads() {
        if (contents == null || pendingChanges.hasMissingChanges()) {
            return false;
        }
        if (lastPulse == null || !lastPulse.allowsAnswersAt(clock.nanoTime())) {
            return false;
        }
        if (interruptionCount != lastPulse.interruptionCountAtStart()) {
            return false;
        }
        return connectionStatus.isConnected();
    }

    synchronized @Nullable NetworkContents findReadableContents() {
        return canAnswerReads() ? contents : null;
    }

    synchronized void awaitRevision(StateRevision revision) {
        // Keep serving unrelated reads while the batch still has time to arrive.
        waitForBatch(revision);
        if (isChangeAccountedFor(revision)) {
            return;
        }
        pendingChanges.require(revision);
        if (changesDuringSnapshot != null) {
            changesDuringSnapshot.require(revision);
        }
        notifyAll();
    }

    private void waitForBatch(StateRevision revision) {
        // The monitor waits in real time even when tests pause the clock for pulses.
        long deadline = System.nanoTime() + waitLimit.toNanos();
        while (canCatchUpWithBatch(revision)) {
            long remaining = deadline - System.nanoTime();
            if (remaining <= 0) {
                return;
            }
            try {
                TimeUnit.NANOSECONDS.timedWait(this, remaining);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            }
        }
    }

    private boolean canCatchUpWithBatch(StateRevision revision) {
        NetworkContents readable = findReadableContents();
        return readable != null && readable.historyId() == revision.historyId() && !readable.includes(revision);
    }

    private boolean isChangeAccountedFor(StateRevision revision) {
        if (previousHistoryId != null && previousHistoryId == revision.historyId()) {
            return true;
        }
        return contents != null && contents.includes(revision);
    }

    synchronized void requireSnapshotAfterWrite() {
        pendingChanges.snapshotReason = LoadReason.NO_REVISION;
        if (changesDuringSnapshot != null) {
            changesDuringSnapshot.snapshotReason = LoadReason.NO_REVISION;
        }
        notifyAll();
    }

    synchronized @Nullable LoadReason requiredSnapshotReason() {
        StateRevision missing = pendingChanges.missingRevision;
        if (contents != null && missing != null && missing.historyId() != contents.historyId()) {
            return LoadReason.HISTORY;
        }
        return pendingChanges.snapshotReason;
    }

    synchronized void beginSnapshot() {
        // The primary guarantees that a snapshot covers every change known before its request.
        changesDuringSnapshot = new PendingChanges();
    }

    synchronized void snapshotFailed() {
        changesDuringSnapshot = null;
    }

    synchronized void publishSnapshot(NetworkContents snapshot, HandledPulse pulse) {
        pendingChanges = Objects.requireNonNull(changesDuringSnapshot, "No snapshot in progress");
        changesDuringSnapshot = null;
        rememberHistory(snapshot.historyId());
        lastPulse = pulse;
        publishContents(snapshot);
    }

    synchronized void publishMetrics(NetworkContents updated, HandledPulse pulse) {
        lastPulse = pulse;
        publishContents(updated);
    }

    synchronized void publishBatch(NetworkContents updated) {
        publishContents(updated);
    }

    private void rememberHistory(long historyId) {
        if (currentHistoryId != null && currentHistoryId != historyId) {
            previousHistoryId = currentHistoryId;
        }
        currentHistoryId = historyId;
    }

    private void publishContents(NetworkContents updated) {
        contents = updated;
        if (pendingChanges.missingRevision != null && isChangeAccountedFor(pendingChanges.missingRevision)) {
            pendingChanges.missingRevision = null;
        }
        notifyAll();
    }

    synchronized void withdrawContents() {
        contents = null;
        changesDuringSnapshot = null;
        notifyAll();
    }

    synchronized void recordInterruption() {
        interruptionCount++;
        notifyAll();
    }

    synchronized long getInterruptionCount() {
        return interruptionCount;
    }

    synchronized boolean wasDisconnectedDuringLastPulse() {
        return lastPulse != null && !lastPulse.connectedAtStartAndEnd();
    }

    private static final class PendingChanges {
        private @Nullable StateRevision missingRevision;
        private @Nullable LoadReason snapshotReason;

        boolean hasMissingChanges() {
            return missingRevision != null || snapshotReason != null;
        }

        void require(StateRevision revision) {
            if (missingRevision == null) {
                missingRevision = revision;
            } else if (missingRevision.historyId() != revision.historyId()) {
                snapshotReason = LoadReason.HISTORY;
            } else if (Long.compareUnsigned(revision.revision(), missingRevision.revision()) > 0) {
                missingRevision = revision;
            }
        }
    }
}
