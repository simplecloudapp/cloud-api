package app.simplecloud.api.internal.networkcopy;

import app.simplecloud.api.internal.nats.NatsClient;
import app.simplecloud.api.internal.nats.NatsSession;
import app.simplecloud.api.web.ApiResponse;
import com.github.benmanes.caffeine.cache.Ticker;
import io.nats.client.Message;
import org.jetbrains.annotations.Nullable;

import java.time.Duration;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

/**
 * This class loader's copy of the network's servers, groups and persistent servers. All clients on the same
 * connection read it. {@link NetworkCopySynchronizer} keeps it current.
 */
public final class NetworkCopy {

    private static final Duration LONGEST_WAIT = Duration.ofSeconds(3);
    private static final Duration LONGEST_START = Duration.ofSeconds(3);

    private final NatsClient natsClient;
    private final Ticker ticker;
    // Completes when the first load has ended, however it ended, or after a few seconds.
    private final CompletableFuture<Void> start = new CompletableFuture<>();

    private @Nullable NetworkContents contents;
    private @Nullable NetworkCopyConfirmation confirmation;
    // The controller logs it with the next load.
    private LoadReason nextLoadReason = LoadReason.START;
    // The newest revision that a write or an event named. The copy must not answer before it has it.
    private @Nullable StateRevision requiredRevision;

    public NetworkCopy(NatsClient natsClient) {
        this(natsClient, Ticker.systemTicker());
    }

    NetworkCopy(NatsClient natsClient, Ticker ticker) {
        this.natsClient = natsClient;
        this.ticker = ticker;
        start.completeOnTimeout(null, LONGEST_START.toMillis(), TimeUnit.MILLISECONDS);
    }

    /**
     * Returns the contents for one read, which then sees a single revision. The first reads wait for the first load.
     * The contents are null when the copy is off or may be outdated. The caller then asks the controller.
     */
    public CompletableFuture<@Nullable NetworkContents> findContentsAfterStart() {
        if (start.isDone()) {
            return CompletableFuture.completedFuture(findReadableContents());
        }
        // The caller's next steps can block, so they must not run on the thread that loads the copy.
        return start.thenApplyAsync(started -> findReadableContents(), Thread::startVirtualThread);
    }

    void finishStart() {
        start.complete(null);
    }

    synchronized @Nullable NetworkContents findReadableContents() {
        if (contents == null) {
            return null;
        }
        // A batch can bring contents back that a write has just discarded.
        if (confirmation == null) {
            return null;
        }
        if (requiredRevision != null && !contents.getRevision().includes(requiredRevision)) {
            return null;
        }
        NatsSession currentSession = natsClient.findSession();
        return confirmation.allowsReads(currentSession, ticker.read()) ? contents : null;
    }

    /**
     * Waits a few seconds for the write, so that callers read what they wrote. If it takes longer, the controller
     * answers reads until the copy has it.
     */
    public void catchUpWithWrite(ApiResponse<?> response) {
        StateRevision revision = RevisionHeaders.read(response);
        if (revision == null) {
            // The copy cannot tell when it has this write.
            discard(LoadReason.WRITE_WITHOUT_REVISION);
            return;
        }
        catchUpWith(revision);
    }

    /** Waits like {@link #catchUpWithWrite}, so that the handlers of the event read what it announces. */
    public void catchUpWithEvent(Message event) {
        StateRevision revision = RevisionHeaders.read(event);
        if (revision != null) {
            catchUpWith(revision);
        }
    }

    private synchronized void catchUpWith(StateRevision revision) {
        waitForRevision(revision);
        // Only after the wait, so that other reads can use the copy meanwhile.
        requireRevision(revision);
    }

    private void waitForRevision(StateRevision revision) {
        // Not the ticker, because threads sleep in real time.
        long deadline = System.nanoTime() + LONGEST_WAIT.toNanos();
        while (isBehind(revision) && System.nanoTime() < deadline) {
            try {
                TimeUnit.NANOSECONDS.timedWait(this, deadline - System.nanoTime());
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            }
        }
    }

    /** An unreadable copy is not behind. The controller answers instead, so nobody needs to wait. */
    private boolean isBehind(StateRevision revision) {
        NetworkContents readable = findReadableContents();
        return readable != null && !readable.getRevision().includes(revision);
    }

    private void requireRevision(StateRevision revision) {
        if (requiredRevision == null || !requiredRevision.includes(revision)) {
            requiredRevision = revision;
        }
    }

    synchronized @Nullable NetworkRows getRows() {
        return contents == null ? null : contents.getRows();
    }

    synchronized LoadReason getNextLoadReason() {
        return nextLoadReason;
    }

    synchronized void storeConfirmedContents(
            NetworkContents newContents,
            NetworkCopyConfirmation newConfirmation
    ) {
        confirmation = newConfirmation;
        // The controller just named the current history, so a revision of another one is outdated.
        if (requiredRevision != null && !requiredRevision.hasSameHistoryAs(newContents.getRevision())) {
            requiredRevision = null;
        }
        storeContents(newContents);
    }

    synchronized void storeContents(NetworkContents newContents) {
        contents = newContents;
        notifyAll();
    }

    synchronized void discard(LoadReason reasonToLoad) {
        if (contents == null) {
            // The first reason counts.
            return;
        }
        contents = null;
        confirmation = null;
        nextLoadReason = reasonToLoad;
        notifyAll();
    }
}
