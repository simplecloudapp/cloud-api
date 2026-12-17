package app.simplecloud.api.internal.networkcopy;

import app.simplecloud.api.CloudApiException;
import app.simplecloud.api.internal.connection.ConnectionStatus;
import org.jetbrains.annotations.Nullable;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

// Snapshot requests and batch processing run outside this lock.
public final class NetworkCopy {
    static final Duration STARTUP_WAIT_LIMIT = Duration.ofSeconds(3);
    static final Duration REVISION_WAIT_LIMIT = Duration.ofSeconds(3);

    private final Clock clock;
    private final ConnectionStatus connectionStatus;
    private final Duration waitLimit;

    private CompletableFuture<Void> startup = CompletableFuture.completedFuture(null);
    private @Nullable NetworkContents contents;
    private @Nullable CopyConfirmation lastConfirmation;
    private long interruptionCount;
    private @Nullable Long currentHistoryId;
    private @Nullable Long previousHistoryId;
    private PendingChanges pendingChanges = new PendingChanges();
    private @Nullable PendingChanges changesDuringSnapshot;

    NetworkCopy(Clock clock, ConnectionStatus connectionStatus, Duration waitLimit) {
        this.clock = clock;
        this.connectionStatus = connectionStatus;
        this.waitLimit = waitLimit;
    }

    void deferReadsUntil(CompletableFuture<Void> initialLoad) {
        // Timing out the load itself would skip it if NATS connects after the deadline.
        startup = initialLoad.copy().completeOnTimeout(null, STARTUP_WAIT_LIMIT.toMillis(), TimeUnit.MILLISECONDS);
    }

    public CompletableFuture<ReadMode> awaitReadMode() {
        if (startup.isDone()) {
            return CompletableFuture.completedFuture(getReadMode());
        }
        return startup.thenApplyAsync(ignored -> getReadMode(), Thread::startVirtualThread);
    }

    private synchronized ReadMode getReadMode() {
        return canAnswerReads() ? ReadMode.LOCAL : ReadMode.HTTP;
    }

    public CompletableFuture<NetworkContents> getReadableContents() {
        NetworkContents readable = findReadableContents();
        if (readable == null) {
            return CompletableFuture.failedFuture(new CloudApiException(
                    CloudApiException.Reason.UNAVAILABLE, "The network copy is no longer available"));
        }
        return CompletableFuture.completedFuture(readable);
    }

    public synchronized @Nullable NetworkContents findReadableContents() {
        return canAnswerReads() ? contents : null;
    }

    private boolean canAnswerReads() {
        if (contents == null) {
            return false;
        }
        if (pendingChanges.blocksReads()) {
            return false;
        }
        if (lastConfirmation == null) {
            return false;
        }
        if (!lastConfirmation.allowsAnswersAt(clock.nanoTime(), interruptionCount)) {
            return false;
        }
        return connectionStatus.isConnected();
    }

    public void awaitEventRevision(@Nullable StateRevision revision) {
        if (revision != null) {
            awaitRevision(revision);
        }
    }

    public void awaitWriteRevision(Map<String, List<String>> responseHeaders) {
        StateRevision revision = StateRevision.fromHttpHeaders(responseHeaders);
        if (revision == null) {
            requireSnapshotAfterWrite();
            return;
        }
        awaitRevision(revision);
    }

    private synchronized void awaitRevision(StateRevision revision) {
        // Keep serving unrelated reads while the batch still has time to arrive.
        waitForBatch(revision);
        if (previousHistoryId != null && revision.historyId() == previousHistoryId) {
            return;
        }
        if (contents != null && contents.includes(revision)) {
            return;
        }
        recordMissingRevision(revision);
    }

    private void recordMissingRevision(StateRevision revision) {
        pendingChanges.requireRevision(revision);
        if (changesDuringSnapshot != null) {
            changesDuringSnapshot.requireRevision(revision);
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
        if (readable == null) {
            return false;
        }
        if (readable.historyId() != revision.historyId()) {
            return false;
        }
        return !readable.includes(revision);
    }

    private synchronized void requireSnapshotAfterWrite() {
        pendingChanges.requireSnapshotAfterWrite();
        if (changesDuringSnapshot != null) {
            changesDuringSnapshot.requireSnapshotAfterWrite();
        }
        notifyAll();
    }

    synchronized @Nullable LoadReason requiredSnapshotReason() {
        return pendingChanges.findSnapshotReason(contents);
    }

    synchronized void beginSnapshot() {
        // The primary guarantees that a snapshot covers every change known before its request.
        changesDuringSnapshot = new PendingChanges();
    }

    synchronized void snapshotFailed() {
        changesDuringSnapshot = null;
    }

    synchronized void publishSnapshot(NetworkContents snapshot, CopyConfirmation confirmation) {
        pendingChanges = Objects.requireNonNull(changesDuringSnapshot, "No snapshot in progress");
        changesDuringSnapshot = null;
        switchToHistory(snapshot.historyId());
        lastConfirmation = confirmation;
        publishContents(snapshot);
    }

    synchronized void publishMetrics(NetworkContents updated, CopyConfirmation confirmation) {
        lastConfirmation = confirmation;
        publishContents(updated);
    }

    synchronized void publishBatch(NetworkContents updated) {
        publishContents(updated);
    }

    private void switchToHistory(long historyId) {
        if (currentHistoryId != null && currentHistoryId != historyId) {
            previousHistoryId = currentHistoryId;
            pendingChanges.discardRevisionFrom(previousHistoryId);
        }
        currentHistoryId = historyId;
    }

    private void publishContents(NetworkContents updated) {
        contents = updated;
        pendingChanges.clearRevisionIfIncludedIn(updated);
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

    synchronized boolean needsReloadAfterInterruption(long interruptionCountAtArrival) {
        // A pulse queued before a disconnect may finish after the connection has recovered.
        return lastConfirmation != null && lastConfirmation.wasInterrupted(interruptionCountAtArrival);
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
            } else if (missingRevision.historyId() != revision.historyId()) {
                snapshotReason = LoadReason.HISTORY;
            } else if (Long.compareUnsigned(revision.revision(), missingRevision.revision()) > 0) {
                missingRevision = revision;
            }
        }

        void requireSnapshotAfterWrite() {
            snapshotReason = LoadReason.NO_REVISION;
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
