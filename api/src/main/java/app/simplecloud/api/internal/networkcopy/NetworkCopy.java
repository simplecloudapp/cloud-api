package app.simplecloud.api.internal.networkcopy;

import app.simplecloud.api.internal.nats.NatsClient;
import app.simplecloud.api.web.ApiResponse;
import com.github.benmanes.caffeine.cache.Ticker;
import io.nats.client.Message;
import org.jetbrains.annotations.Nullable;

import java.time.Duration;
import java.util.concurrent.TimeUnit;

/**
 * This class loader's copy of the network's servers, groups and persistent servers. All clients on the same
 * connection read it. {@link NetworkCopySynchronizer} keeps it current.
 */
public final class NetworkCopy {

    private static final Duration CHANGE_TIMEOUT = Duration.ofSeconds(3);

    private final NatsClient natsClient;
    private final Ticker ticker;

    private @Nullable NetworkContents contents;
    private @Nullable NetworkCopyConfirmation confirmation;
    // Why there are no contents.
    private LoadReason loadReason = LoadReason.START;
    // The newest revision that a write or an event named. The copy must not answer with an older one.
    private @Nullable StateRevision announcedRevision;

    public NetworkCopy(NatsClient natsClient) {
        this(natsClient, Ticker.systemTicker());
    }

    NetworkCopy(NatsClient natsClient, Ticker ticker) {
        this.natsClient = natsClient;
        this.ticker = ticker;
    }

    /** Returns null when the copy is off or may be outdated. The caller then asks the controller. */
    public synchronized @Nullable NetworkContents findReadableContents() {
        if (contents == null || confirmation == null) {
            return null;
        }
        if (announcedRevision != null && !contents.getRevision().includes(announcedRevision)) {
            return null;
        }
        if (!confirmation.allowsReads(natsClient.findSession(), ticker.read())) {
            return null;
        }
        return contents;
    }

    /** Waits until the copy shows the write, so that callers read what they wrote. */
    public void awaitWrite(ApiResponse<?> response) {
        StateRevision revision = RevisionHeaders.read(response);
        if (revision == null) {
            discard(LoadReason.WRITE_WITHOUT_REVISION);
            return;
        }
        catchUpWith(revision);
    }

    /** Waits until the copy shows the event, so that its handlers read what it announces. */
    public void awaitEvent(Message event) {
        StateRevision revision = RevisionHeaders.read(event);
        if (revision != null) {
            catchUpWith(revision);
        }
    }

    private synchronized void catchUpWith(StateRevision revision) {
        waitForChange(revision);
        rejectContentsBefore(revision);
    }

    /** Other reads can use the copy during the wait. */
    private void waitForChange(StateRevision revision) {
        long deadline = System.nanoTime() + CHANGE_TIMEOUT.toNanos();
        while (isReadableWithout(revision) && System.nanoTime() < deadline) {
            try {
                TimeUnit.NANOSECONDS.timedWait(this, deadline - System.nanoTime());
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            }
        }
    }

    private boolean isReadableWithout(StateRevision revision) {
        NetworkContents readable = findReadableContents();
        return readable != null && !readable.getRevision().includes(revision);
    }

    private void rejectContentsBefore(StateRevision revision) {
        if (announcedRevision == null || !announcedRevision.includes(revision)) {
            announcedRevision = revision;
        }
    }

    synchronized @Nullable NetworkRows getRows() {
        return contents == null ? null : contents.getRows();
    }

    synchronized LoadReason getLoadReason() {
        return loadReason;
    }

    synchronized void update(NetworkContents newContents) {
        contents = newContents;
        notifyAll();
    }

    synchronized void confirm(NetworkContents newContents, NetworkCopyConfirmation newConfirmation) {
        confirmation = newConfirmation;
        // The controller just named the current history, so a revision of another one is outdated.
        if (announcedRevision != null && !announcedRevision.isSameHistory(newContents.getRevision())) {
            announcedRevision = null;
        }
        update(newContents);
    }

    synchronized void discard(LoadReason reason) {
        if (contents == null) {
            return;
        }
        contents = null;
        confirmation = null;
        loadReason = reason;
        notifyAll();
    }
}
