package app.simplecloud.api.internal.networkcopy;

import org.jetbrains.annotations.Nullable;

import java.util.concurrent.CompletableFuture;

/**
 * What the plugin APIs use of the network copy: a copy of the network's servers, server groups and persistent
 * servers that the {@code CloudApi} instances of one class loader share.
 *
 * <p>The Controller decides per network whether clients keep a copy and whether it answers reads. While the copy
 * answers, reads use it instead of HTTP. Writes and events wait briefly until the copy shows their change, so that a
 * plugin reads what it wrote and what an event announced.
 */
public interface NetworkCopySynchronizer {

    /**
     * Completes when the first snapshot load ends, or after three seconds at most. Reads wait for it, so that even
     * the first reads of a network in answer mode are local. It never fails.
     */
    CompletableFuture<Void> awaitStartup();

    /**
     * Whether reads may use the copy now: the Controller lets it answer, a recent pulse or snapshot confirmed it, the
     * NATS connection is up and the copy shows every write and event that had to wait too long for it.
     */
    boolean isCopyAnswering();

    /**
     * Returns the copy that may answer reads now. The future fails with {@code UNAVAILABLE} if the copy stopped
     * answering since a read chose it; a retry of the read uses HTTP.
     */
    CompletableFuture<NetworkCopy> getAnsweringCopy();

    /**
     * Waits up to three seconds until the copy shows a successful write, so that a read after the write sees it.
     * Until the copy shows the write, reads use HTTP. A write that named no revision waits for nothing, and reads
     * use HTTP until a snapshot loaded after it arrives.
     *
     * @param writeRevision the revision the write response named, or null if it named none
     */
    void awaitWrite(@Nullable StateRevision writeRevision);

    /**
     * Waits up to three seconds until the copy shows the change an event announces, so that a handler that reads
     * sees it. An event that names no revision, or a revision of another history than the copy's, waits for
     * nothing.
     *
     * @param eventRevision the revision the event named, or null if it named none
     */
    void awaitEvent(@Nullable StateRevision eventRevision);
}
