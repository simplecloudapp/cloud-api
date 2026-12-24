package app.simplecloud.api.internal.persistentserver;

import app.simplecloud.api.internal.networkcopy.ListFilters;
import app.simplecloud.api.internal.networkcopy.NetworkContents;
import app.simplecloud.api.persistentserver.PersistentServer;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;

/** Reads persistent servers from the network copy. Filters like the controller. */
final class NetworkCopyPersistentServerReader implements PersistentServerReader {

    private final NetworkContents contents;

    NetworkCopyPersistentServerReader(NetworkContents contents) {
        this.contents = contents;
    }

    @Override
    public CompletableFuture<Optional<PersistentServer>> findPersistentServerById(String id) {
        PersistentServer persistentServer = contents.findPersistentServer(id);
        return CompletableFuture.completedFuture(Optional.ofNullable(persistentServer));
    }

    @Override
    public CompletableFuture<Optional<PersistentServer>> findPersistentServerByName(String name) {
        for (PersistentServer persistentServer : contents.getPersistentServers()) {
            if (persistentServer.getName().equals(name)) {
                return CompletableFuture.completedFuture(Optional.of(persistentServer));
            }
        }
        return CompletableFuture.completedFuture(Optional.empty());
    }

    @Override
    public CompletableFuture<List<PersistentServer>> listPersistentServers(PersistentServerListRequest request) {
        List<PersistentServer> persistentServers = new ArrayList<>();
        for (PersistentServer persistentServer : contents.getPersistentServers()) {
            if (hasReachedLimit(persistentServers, request)) {
                break;
            }
            if (matches(persistentServer, request)) {
                persistentServers.add(persistentServer);
            }
        }
        return CompletableFuture.completedFuture(Collections.unmodifiableList(persistentServers));
    }

    private static boolean matches(PersistentServer persistentServer, PersistentServerListRequest request) {
        boolean allowsActiveFlag = request.active() == null || request.active().equals(persistentServer.isActive());
        return allowsActiveFlag
                && ListFilters.allowsId(request.serverhostId(), persistentServer.getServerhostId())
                && ListFilters.allowsAny(request.tags(), persistentServer.getTags());
    }

    private static boolean hasReachedLimit(
            List<PersistentServer> persistentServers,
            PersistentServerListRequest request
    ) {
        return request.limit() != null && persistentServers.size() >= request.limit();
    }
}
