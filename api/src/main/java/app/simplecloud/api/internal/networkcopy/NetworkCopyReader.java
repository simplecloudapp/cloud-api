package app.simplecloud.api.internal.networkcopy;

import org.jetbrains.annotations.Nullable;

import java.time.Duration;
import java.util.concurrent.TimeUnit;

// Snapshot requests and batch processing run outside this lock. Plugin reads never wait for HTTP.
final class NetworkCopyReader {
    private final NetworkCopyClock clock;
    private final ConnectionStatus connectionStatus;
    private final Duration waitLimit;

    private @Nullable NetworkContents contents;
    private @Nullable HandledPulse lastPulse;
    private long interruptionCount;
    private @Nullable Long currentHistory;
    private @Nullable Long previousHistory;
    private PendingChanges pending = new PendingChanges();
    private @Nullable PendingChanges duringSnapshot;

    NetworkCopyReader(NetworkCopyClock clock, ConnectionStatus connectionStatus, Duration waitLimit) {
        this.clock = clock;
        this.connectionStatus = connectionStatus;
        this.waitLimit = waitLimit;
    }

    synchronized @Nullable NetworkContents findReadableContents() {
        if (contents == null || pending.hasMissingChanges()) {
            return null;
        }
        if (lastPulse == null || !lastPulse.allowsAnswersAt(clock.nanoTime())) {
            return null;
        }
        if (interruptionCount != lastPulse.interruptionCountAtStart()) {
            return null;
        }
        if (!connectionStatus.isConnected()) {
            return null;
        }
        return contents;
    }

    synchronized void awaitRevision(StateRevision revision) {
        // Keep serving unrelated reads while the batch still has time to arrive.
        waitForBatch(revision);
        if (isChangeAccountedFor(revision)) {
            return;
        }
        pending.require(revision);
        if (duringSnapshot != null) {
            duringSnapshot.require(revision);
        }
        notifyAll();
    }

    private void waitForBatch(StateRevision revision) {
        long deadline = System.nanoTime() + waitLimit.toNanos();
        while (true) {
            NetworkContents readable = findReadableContents();
            if (readable == null || readable.historyId() != revision.historyId() || readable.includes(revision)) {
                return;
            }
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

    private boolean isChangeAccountedFor(StateRevision revision) {
        if (previousHistory != null && previousHistory == revision.historyId()) {
            return true;
        }
        return contents != null && contents.includes(revision);
    }

    synchronized void requireSnapshotAfterWrite() {
        pending.snapshotNeeded = LoadReason.NO_REVISION;
        if (duringSnapshot != null) {
            duringSnapshot.snapshotNeeded = LoadReason.NO_REVISION;
        }
        notifyAll();
    }

    synchronized @Nullable LoadReason requiredSnapshotReason() {
        if (contents != null && pending.missingRevision != null
                && pending.missingRevision.historyId() != contents.historyId()) {
            return LoadReason.HISTORY;
        }
        return pending.snapshotNeeded;
    }

    synchronized void beginSnapshot() {
        // The primary guarantees that a snapshot covers every change known before its request.
        duringSnapshot = new PendingChanges();
    }

    synchronized void snapshotFailed() {
        duringSnapshot = null;
    }

    synchronized void publishPulse(NetworkContents updated, HandledPulse pulse) {
        if (duringSnapshot != null) {
            rememberHistory(updated.historyId());
            pending = duringSnapshot;
            duringSnapshot = null;
        }
        lastPulse = pulse;
        publishContents(updated);
    }

    private void rememberHistory(long history) {
        if (currentHistory != null && currentHistory != history) {
            previousHistory = currentHistory;
        }
        currentHistory = history;
    }

    synchronized void publishContents(NetworkContents updated) {
        contents = updated;
        if (pending.missingRevision != null && isChangeAccountedFor(pending.missingRevision)) {
            pending.missingRevision = null;
        }
        notifyAll();
    }

    synchronized void withdrawContents() {
        contents = null;
        duringSnapshot = null;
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
        private @Nullable LoadReason snapshotNeeded;

        boolean hasMissingChanges() {
            return missingRevision != null || snapshotNeeded != null;
        }

        void require(StateRevision revision) {
            if (missingRevision == null) {
                missingRevision = revision;
            } else if (missingRevision.historyId() != revision.historyId()) {
                snapshotNeeded = LoadReason.HISTORY;
            } else if (Long.compareUnsigned(revision.revision(), missingRevision.revision()) > 0) {
                missingRevision = revision;
            }
        }
    }
}
