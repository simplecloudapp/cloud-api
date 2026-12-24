package app.simplecloud.api.internal.persistentserver;

import app.simplecloud.api.cache.QueryCache;
import app.simplecloud.api.internal.cache.PersistentServerCacheKeys;
import app.simplecloud.api.internal.networkcopy.NetworkContents;
import app.simplecloud.api.internal.web.ListFilters;
import app.simplecloud.api.persistentserver.PersistentServer;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;

/**
 * Reads persistent servers from the network copy. Filters like the controller.
 *
 * <p>Each read drops the cached answer to the same query. Otherwise callers could go back to that older answer
 * when the copy stops answering.
 */
final class CopiedPersistentServerReader implements PersistentServerReader {

    private final NetworkContents contents;
    private final QueryCache cache;

    CopiedPersistentServerReader(NetworkContents contents, QueryCache cache) {
        this.contents = contents;
        this.cache = cache;
    }

    @Override
    public CompletableFuture<Optional<PersistentServer>> findPersistentServerById(String id) {
        cache.invalidate(PersistentServerCacheKeys.createIdKey(id));
        PersistentServer persistentServer = contents.findPersistentServer(id);
        return CompletableFuture.completedFuture(Optional.ofNullable(persistentServer));
    }

    @Override
    public CompletableFuture<Optional<PersistentServer>> findPersistentServerByName(String name) {
        cache.invalidate(PersistentServerCacheKeys.createNameKey(name));
        for (PersistentServer persistentServer : contents.listPersistentServers()) {
            if (persistentServer.getName().equals(name)) {
                return CompletableFuture.completedFuture(Optional.of(persistentServer));
            }
        }
        return CompletableFuture.completedFuture(Optional.empty());
    }

    @Override
    public CompletableFuture<List<PersistentServer>> listPersistentServers(PersistentServerListRequest request) {
        cache.invalidate(request.cacheKey());
        List<PersistentServer> persistentServers = new ArrayList<>();
        for (PersistentServer persistentServer : contents.listPersistentServers()) {
            if (isFull(persistentServers, request)) {
                break;
            }
            if (matches(persistentServer, request)) {
                persistentServers.add(persistentServer);
            }
        }
        return CompletableFuture.completedFuture(persistentServers);
    }

    private static boolean matches(PersistentServer persistentServer, PersistentServerListRequest request) {
        boolean allowsActiveFlag = request.active() == null || request.active().equals(persistentServer.isActive());
        return allowsActiveFlag
                && ListFilters.allowsId(request.serverhostId(), persistentServer.getServerhostId())
                && ListFilters.allowsAny(request.tags(), persistentServer.getTags());
    }

    private static boolean isFull(List<PersistentServer> persistentServers, PersistentServerListRequest request) {
        return request.limit() != null && persistentServers.size() >= request.limit();
    }
}
