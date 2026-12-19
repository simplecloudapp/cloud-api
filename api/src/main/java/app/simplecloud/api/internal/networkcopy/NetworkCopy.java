package app.simplecloud.api.internal.networkcopy;

import app.simplecloud.api.CloudApiException;
import app.simplecloud.api.group.Group;
import app.simplecloud.api.internal.connection.ConnectionStatus;
import app.simplecloud.api.internal.query.GroupFilters;
import app.simplecloud.api.internal.query.GroupReadApi;
import app.simplecloud.api.internal.query.PersistentServerFilters;
import app.simplecloud.api.internal.query.PersistentServerReadApi;
import app.simplecloud.api.internal.query.ServerFilters;
import app.simplecloud.api.internal.query.ServerReadApi;
import app.simplecloud.api.persistentserver.PersistentServer;
import app.simplecloud.api.server.Server;
import app.simplecloud.api.server.ServerQuery;
import org.jetbrains.annotations.Nullable;

import java.time.Duration;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

// Snapshot requests and batch processing run outside this lock.
public final class NetworkCopy implements ServerReadApi, GroupReadApi, PersistentServerReadApi {
    private static final Duration STARTUP_WAIT_LIMIT = Duration.ofSeconds(3);
    static final Duration REVISION_WAIT_LIMIT = Duration.ofSeconds(3);

    private final Clock clock;
    private final ConnectionStatus connectionStatus;
    private final Duration waitLimit;

    private @Nullable CompletableFuture<Void> firstReadWait;
    private @Nullable NetworkContents contents;
    private @Nullable CopyConfirmation lastConfirmation;
    private long connectionChangeCount;
    private @Nullable Long currentHistoryId;
    private @Nullable Long previousHistoryId;
    private PendingChanges pendingChanges = new PendingChanges();
    private @Nullable PendingChanges changesDuringSnapshot;

    public NetworkCopy(ConnectionStatus connectionStatus) {
        this(new SystemClock(), connectionStatus, REVISION_WAIT_LIMIT);
    }

    NetworkCopy(Clock clock, ConnectionStatus connectionStatus, Duration waitLimit) {
        this.clock = clock;
        this.connectionStatus = connectionStatus;
        this.waitLimit = waitLimit;
    }

    void deferFirstReads() {
        firstReadWait = new CompletableFuture<Void>()
                .completeOnTimeout(null, STARTUP_WAIT_LIMIT.toMillis(), TimeUnit.MILLISECONDS);
    }

    void releaseFirstReads() {
        if (firstReadWait != null) {
            firstReadWait.complete(null);
        }
    }

    public CompletableFuture<ReadMode> awaitReadMode() {
        if (firstReadWait != null && !firstReadWait.isDone()) {
            return firstReadWait.thenApplyAsync(ignored -> getReadMode(), Thread::startVirtualThread);
        }
        return CompletableFuture.completedFuture(getReadMode());
    }

    private ReadMode getReadMode() {
        return canAnswerReads() ? ReadMode.LOCAL : ReadMode.HTTP;
    }

    @Override
    public CompletableFuture<Optional<Server>> findServerById(String id) {
        return getReadableContents()
                .thenApply(contents -> Optional.ofNullable(contents.findServerById(id)));
    }

    @Override
    public CompletableFuture<Optional<Server>> findServerByNumericalId(String groupName, int numericalId) {
        return getReadableContents()
                .thenApply(contents -> Optional.ofNullable(contents.findServerByNumericalId(groupName, numericalId)));
    }

    @Override
    public CompletableFuture<List<Server>> listServersByGroup(String groupName) {
        ServerQuery query = ServerQuery.create()
                .filterByServerGroupName(groupName);
        return listServers(ServerFilters.copyOf(query));
    }

    @Override
    public CompletableFuture<List<Server>> listServers(@Nullable ServerFilters filters) {
        return getReadableContents()
                .thenApply(contents -> contents.listServers(filters));
    }

    @Override
    public CompletableFuture<Optional<Group>> findGroupByName(String name) {
        return getReadableContents()
                .thenApply(contents -> Optional.ofNullable(contents.findGroupByName(name)));
    }

    @Override
    public CompletableFuture<Optional<Group>> findGroupById(String id) {
        return getReadableContents()
                .thenApply(contents -> Optional.ofNullable(contents.findGroupById(id)));
    }

    @Override
    public CompletableFuture<List<Group>> listGroups(@Nullable GroupFilters filters) {
        return getReadableContents()
                .thenApply(contents -> contents.listGroups(filters));
    }

    @Override
    public CompletableFuture<Optional<PersistentServer>> findPersistentServerById(String id) {
        return getReadableContents()
                .thenApply(contents -> Optional.ofNullable(contents.findPersistentServerById(id)));
    }

    @Override
    public CompletableFuture<Optional<PersistentServer>> findPersistentServerByName(String name) {
        return getReadableContents()
                .thenApply(contents -> Optional.ofNullable(contents.findPersistentServerByName(name)));
    }

    @Override
    public CompletableFuture<List<PersistentServer>> listPersistentServers(@Nullable PersistentServerFilters filters) {
        return getReadableContents()
                .thenApply(contents -> contents.listPersistentServers(filters));
    }

    private CompletableFuture<NetworkContents> getReadableContents() {
        NetworkContents readable = findReadableContents();
        if (readable == null) {
            return CompletableFuture.failedFuture(new CloudApiException(
                    CloudApiException.Reason.UNAVAILABLE, "The network copy is no longer available"));
        }
        return CompletableFuture.completedFuture(readable);
    }

    synchronized @Nullable NetworkContents findReadableContents() {
        return canAnswerReads() ? contents : null;
    }

    public synchronized boolean canAnswerReads() {
        if (contents == null) {
            return false;
        }
        if (pendingChanges.blocksReads()) {
            return false;
        }
        if (lastConfirmation == null) {
            return false;
        }
        if (!lastConfirmation.allowsAnswersAt(clock.nanoTime(), connectionChangeCount)) {
            return false;
        }
        return connectionStatus.isConnected();
    }

    public void awaitEventRevision(@Nullable StateRevision revision) {
        if (revision != null) {
            awaitRevisionOrBlockLocalReads(revision);
        }
    }

    public void awaitWriteRevision(@Nullable StateRevision revision) {
        if (revision == null) {
            requireSnapshotAfterWrite();
            return;
        }
        awaitRevisionOrBlockLocalReads(revision);
    }

    private synchronized void awaitRevisionOrBlockLocalReads(StateRevision revision) {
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

    synchronized void publishConfirmedContents(NetworkContents updated, CopyConfirmation confirmation) {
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

    synchronized boolean hasContents() {
        return contents != null;
    }

    synchronized @Nullable IndexedNetworkState stateForUpdate() {
        return contents == null ? null : contents.state();
    }

    synchronized void suspendLocalReads() {
        lastConfirmation = null;
        notifyAll();
    }

    synchronized void withdrawContents() {
        contents = null;
        changesDuringSnapshot = null;
        notifyAll();
    }

    synchronized void recordConnectionChange() {
        connectionChangeCount++;
        notifyAll();
    }

    synchronized long getConnectionChangeCount() {
        return connectionChangeCount;
    }

    synchronized boolean needsReloadAfterInterruption(long connectionChangeCountAtStart) {
        // A pulse queued before a disconnect may finish after the connection has recovered.
        return lastConfirmation != null && lastConfirmation.wasInterrupted(connectionChangeCountAtStart);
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
