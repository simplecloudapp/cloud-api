package app.simplecloud.api.internal.server;

import app.simplecloud.api.cache.QueryCache;
import app.simplecloud.api.cache.QueryKey;
import app.simplecloud.api.internal.cache.RetryingLookups;
import app.simplecloud.api.internal.cache.ServerCacheKeys;
import app.simplecloud.api.internal.web.ControllerRequestRunner;
import app.simplecloud.api.server.Server;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;

/** Reads servers from the cache, and asks the controller for what the cache does not hold. */
final class CachedServerReader implements ServerReader {

    private final QueryCache cache;
    private final HttpServerReader httpServerReader;
    private final ControllerRequestRunner requestRunner;

    CachedServerReader(QueryCache cache, HttpServerReader httpServerReader, ControllerRequestRunner requestRunner) {
        this.cache = cache;
        this.httpServerReader = httpServerReader;
        this.requestRunner = requestRunner;
    }

    @Override
    public CompletableFuture<Optional<Server>> findServerById(String id) {
        return RetryingLookups.findOne(cache, ServerCacheKeys.createIdKey(id), () -> requestServerById(id));
    }

    @Override
    public CompletableFuture<Optional<Server>> findServerByNumericalId(String groupName, int numericalId) {
        QueryKey cacheKey = ServerCacheKeys.createNumericalIdKey(groupName, numericalId);
        return RetryingLookups.findOne(
                cache,
                cacheKey,
                () -> requestServerByNumericalId(groupName, numericalId)
        );
    }

    @Override
    public CompletableFuture<List<Server>> listServers(ServerListRequest request) {
        // Every caller gets the cached list, so each one needs its own copy to edit.
        return fetchServers(request).thenApply(ArrayList::new);
    }

    private CompletableFuture<List<Server>> fetchServers(ServerListRequest request) {
        if (request.isExactLookup()) {
            return RetryingLookups.listMatches(cache, request.cacheKey(), () -> requestServers(request));
        }
        return cache.fetch(request.cacheKey(), () -> requestServers(request));
    }

    private CompletableFuture<Server> requestServerById(String id) {
        return requestRunner.call(() -> httpServerReader.findServerById(id));
    }

    private CompletableFuture<Server> requestServerByNumericalId(String groupName, int numericalId) {
        return requestRunner.call(() -> httpServerReader.findServerByNumericalId(groupName, numericalId));
    }

    private CompletableFuture<List<Server>> requestServers(ServerListRequest request) {
        return requestRunner.call(() -> httpServerReader.listServers(request));
    }
}
