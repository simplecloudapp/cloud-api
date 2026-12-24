package app.simplecloud.api.internal.persistentserver;

import app.simplecloud.api.cache.QueryCache;
import app.simplecloud.api.internal.cache.RetryingLookups;
import app.simplecloud.api.internal.cache.PersistentServerCacheKeys;
import app.simplecloud.api.internal.web.ControllerRequestRunner;
import app.simplecloud.api.persistentserver.PersistentServer;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;

/** Reads persistent servers from the cache, and asks the controller for what the cache does not hold. */
final class CachedPersistentServerReader implements PersistentServerReader {

    private final QueryCache cache;
    private final HttpPersistentServerReader httpPersistentServerReader;
    private final ControllerRequestRunner requestRunner;

    CachedPersistentServerReader(
            QueryCache cache,
            HttpPersistentServerReader httpPersistentServerReader,
            ControllerRequestRunner requestRunner
    ) {
        this.cache = cache;
        this.httpPersistentServerReader = httpPersistentServerReader;
        this.requestRunner = requestRunner;
    }

    @Override
    public CompletableFuture<Optional<PersistentServer>> findPersistentServerById(String id) {
        return RetryingLookups.findOne(
                cache,
                PersistentServerCacheKeys.createIdKey(id),
                () -> requestPersistentServerById(id)
        );
    }

    @Override
    public CompletableFuture<Optional<PersistentServer>> findPersistentServerByName(String name) {
        return RetryingLookups.findOne(
                cache,
                PersistentServerCacheKeys.createNameKey(name),
                () -> requestPersistentServerByName(name)
        );
    }

    @Override
    public CompletableFuture<List<PersistentServer>> listPersistentServers(PersistentServerListRequest request) {
        // Every caller gets the cached list, so each one needs its own copy to edit.
        return cache.fetch(request.cacheKey(), () -> requestPersistentServers(request)).thenApply(ArrayList::new);
    }

    private CompletableFuture<PersistentServer> requestPersistentServerById(String id) {
        return requestRunner.call(() -> httpPersistentServerReader.findPersistentServerById(id));
    }

    private CompletableFuture<PersistentServer> requestPersistentServerByName(String name) {
        return requestRunner.call(() -> httpPersistentServerReader.findPersistentServerByName(name));
    }

    private CompletableFuture<List<PersistentServer>> requestPersistentServers(PersistentServerListRequest request) {
        return requestRunner.call(() -> httpPersistentServerReader.listPersistentServers(request));
    }
}
