package app.simplecloud.api.internal.persistentserver;

import app.simplecloud.api.internal.networkcopy.CopiedPersistentServer;
import app.simplecloud.api.internal.networkcopy.NetworkCopy;
import app.simplecloud.api.internal.networkcopy.NetworkCopySynchronizer;
import app.simplecloud.api.persistentserver.PersistentServer;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;

/**
 * Reads persistent servers from the network copy, with the filters and order of the Controller's persistent server
 * list.
 */
final class LocalPersistentServerReadApi implements InternalPersistentServerReadApi {

    private final NetworkCopySynchronizer networkCopySynchronizer;

    LocalPersistentServerReadApi(NetworkCopySynchronizer networkCopySynchronizer) {
        this.networkCopySynchronizer = networkCopySynchronizer;
    }

    @Override
    public CompletableFuture<Optional<PersistentServer>> findPersistentServerById(String id) {
        return networkCopySynchronizer.getAnsweringCopy()
                .thenApply(copy -> copy.findPersistentServer(id).map(PersistentServer.class::cast));
    }

    @Override
    public CompletableFuture<Optional<PersistentServer>> findPersistentServerByName(String name) {
        return networkCopySynchronizer.getAnsweringCopy().thenApply(copy -> copy.persistentServers().stream()
                .filter(persistentServer -> persistentServer.getName().equals(name))
                .<PersistentServer>map(PersistentServer.class::cast)
                .findFirst());
    }

    @Override
    public CompletableFuture<List<PersistentServer>> findPersistentServers(PersistentServerFilter filter) {
        return networkCopySynchronizer.getAnsweringCopy().thenApply(copy -> findMatches(copy, filter));
    }

    private static List<PersistentServer> findMatches(NetworkCopy copy, PersistentServerFilter filter) {
        List<PersistentServer> matches = new ArrayList<>();
        for (CopiedPersistentServer persistentServer : copy.persistentServers()) {
            if (filter.limit() != null && matches.size() == filter.limit()) {
                break;
            }
            if (matches(persistentServer, filter)) {
                matches.add(persistentServer);
            }
        }
        return Collections.unmodifiableList(matches);
    }

    private static boolean matches(CopiedPersistentServer persistentServer, PersistentServerFilter filter) {
        if (!filter.tags().isEmpty() && Collections.disjoint(persistentServer.getTags(), filter.tags())) {
            return false;
        }
        if (filter.active() != null && !filter.active().equals(persistentServer.isActive())) {
            return false;
        }
        if (filter.serverhostId() != null && !filter.serverhostId().equals(persistentServer.getServerhostId())) {
            return false;
        }
        return true;
    }
}
