package app.simplecloud.api.internal.networkcopy;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

/**
 * The writes and events that wait until the copy shows their change.
 */
final class RevisionWaiters {

    private final Map<CompletableFuture<Void>, StateRevision> revisionsByWaiter = new HashMap<>();

    CompletableFuture<Void> add(StateRevision revision) {
        CompletableFuture<Void> waiter = new CompletableFuture<>();
        revisionsByWaiter.put(waiter, revision);
        return waiter;
    }

    void remove(CompletableFuture<Void> waiter) {
        revisionsByWaiter.remove(waiter);
    }

    void releaseShownBy(NetworkCopy copy) {
        Iterator<Map.Entry<CompletableFuture<Void>, StateRevision>> entries = revisionsByWaiter.entrySet().iterator();
        while (entries.hasNext()) {
            Map.Entry<CompletableFuture<Void>, StateRevision> entry = entries.next();
            if (copy.shows(entry.getValue())) {
                entry.getKey().complete(null);
                entries.remove();
            }
        }
    }

    void releaseAll() {
        revisionsByWaiter.keySet().forEach(waiter -> waiter.complete(null));
        revisionsByWaiter.clear();
    }
}
