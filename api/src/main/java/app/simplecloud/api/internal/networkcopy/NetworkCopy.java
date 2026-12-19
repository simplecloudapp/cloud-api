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
import build.buf.gen.simplecloud.controller.v2.StateCopyMode;
import org.jetbrains.annotations.Nullable;

import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

// Snapshot requests and batch processing run outside this lock.
public final class NetworkCopy implements ServerReadApi, GroupReadApi, PersistentServerReadApi {
    private static final Duration STARTUP_WAIT_LIMIT = Duration.ofSeconds(3);
    static final Duration REVISION_WAIT_LIMIT = Duration.ofSeconds(3);

    private final Clock clock;
    private final ConnectionStatus connectionStatus;
    private final Duration revisionWaitLimit;
    private final NetworkRevisions revisions = new NetworkRevisions();

    private @Nullable CompletableFuture<Void> startupWait;
    private @Nullable NetworkContents contents;
    private @Nullable CopyConfirmation lastConfirmation;
    private long connectionChangeCount;

    public NetworkCopy(ConnectionStatus connectionStatus) {
        this(new SystemClock(), connectionStatus, REVISION_WAIT_LIMIT);
    }

    NetworkCopy(Clock clock, ConnectionStatus connectionStatus, Duration revisionWaitLimit) {
        this.clock = clock;
        this.connectionStatus = connectionStatus;
        this.revisionWaitLimit = revisionWaitLimit;
    }

    void deferReadsDuringStartup() {
        startupWait = new CompletableFuture<Void>()
                .completeOnTimeout(null, STARTUP_WAIT_LIMIT.toMillis(), TimeUnit.MILLISECONDS);
    }

    void releaseWaitingReads() {
        if (startupWait != null) {
            startupWait.complete(null);
        }
    }

    public CompletableFuture<ReadMode> awaitReadMode() {
        if (startupWait != null && !startupWait.isDone()) {
            return startupWait.thenApplyAsync(ignored -> getReadMode(), Thread::startVirtualThread);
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
        if (revisions.hasMissingChanges()) {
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
        if (revisions.belongsToPreviousHistory(revision)) {
            return;
        }
        if (contents != null && contents.includes(revision)) {
            return;
        }
        revisions.recordMissingRevision(revision);
        notifyAll();
    }

    private void waitForBatch(StateRevision revision) {
        // The monitor waits in real time even when tests pause the clock for pulses.
        long deadline = System.nanoTime() + revisionWaitLimit.toNanos();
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
        revisions.recordWriteWithoutRevision();
        notifyAll();
    }

    synchronized @Nullable LoadReason requiredSnapshotReason() {
        return revisions.requiredSnapshotReason(contents);
    }

    synchronized void beginSnapshot() {
        revisions.beginSnapshot();
    }

    synchronized void snapshotFailed() {
        revisions.cancelSnapshot();
    }

    synchronized void publishContents(NetworkContents updated) {
        contents = updated;
        revisions.clearChangesIncludedIn(updated);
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
        revisions.cancelSnapshot();
        notifyAll();
    }

    synchronized void recordConnectionChange() {
        connectionChangeCount++;
        notifyAll();
    }

    synchronized Update beginUpdate() {
        return new Update(connectionChangeCount, connectionStatus.isConnected());
    }

    final class Update {
        private final long connectionChangeCountAtStart;
        private final boolean connectedAtStart;

        private Update(long connectionChangeCountAtStart, boolean connectedAtStart) {
            this.connectionChangeCountAtStart = connectionChangeCountAtStart;
            this.connectedAtStart = connectedAtStart;
        }

        boolean needsReloadAfterInterruption() {
            synchronized (NetworkCopy.this) {
                return lastConfirmation != null && lastConfirmation.wasInterrupted(connectionChangeCountAtStart);
            }
        }

        void publishSnapshot(NetworkContents snapshot, StateCopyMode mode) {
            synchronized (NetworkCopy.this) {
                lastConfirmation = createConfirmation(mode);
                revisions.acceptSnapshot(snapshot.historyId());
                publishContents(snapshot);
            }
        }

        void publishConfirmedContents(NetworkContents updated, StateCopyMode mode) {
            synchronized (NetworkCopy.this) {
                lastConfirmation = createConfirmation(mode);
                publishContents(updated);
            }
        }

        private CopyConfirmation createConfirmation(StateCopyMode mode) {
            boolean connectedAtBothEnds = connectedAtStart && connectionStatus.isConnected();
            return new CopyConfirmation(clock.nanoTime(), connectionChangeCountAtStart, connectedAtBothEnds, mode);
        }
    }
}
