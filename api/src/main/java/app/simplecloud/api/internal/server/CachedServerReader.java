package app.simplecloud.api.internal.server;

import app.simplecloud.api.cache.QueryCache;
import app.simplecloud.api.internal.cache.RetryingLookups;
import app.simplecloud.api.internal.cache.ServerCacheKeys;
import app.simplecloud.api.internal.web.ControllerRequestRunner;
import app.simplecloud.api.server.Server;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;

/** Reads servers from the cache, and asks the controller for what the cache does not hold. */
final class CachedServerReader {

    private final QueryCache cache;
    private final HttpServerReader httpServerReader;
    private final ControllerRequestRunner requestRunner;

    CachedServerReader(QueryCache cache, HttpServerReader httpServerReader, ControllerRequestRunner requestRunner) {
        this.cache = cache;
        this.httpServerReader = httpServerReader;
        this.requestRunner = requestRunner;
    }

    CompletableFuture<Optional<Server>> findServerById(String id) {
        return RetryingLookups.findOne(cache, ServerCacheKeys.byId(id), () -> requestServerById(id));
    }

    CompletableFuture<Optional<Server>> findServerByNumericalId(String groupName, int numericalId) {
        ServerListRequest request = ServerListRequest.withNumericalId(groupName, numericalId);
        return RetryingLookups.findOne(
                cache,
                request.cacheKey(),
                () -> requestServerByNumericalId(request, numericalId)
        );
    }

    CompletableFuture<List<Server>> listServers(ServerListRequest request) {
        if (request.isExactLookup()) {
            return RetryingLookups.listMatches(cache, request.cacheKey(), () -> requestServers(request));
        }
        return cache.fetch(request.cacheKey(), () -> requestServers(request));
    }

    private CompletableFuture<Server> requestServerById(String id) {
        return requestRunner.call(() -> httpServerReader.findServerById(id));
    }

    private CompletableFuture<Server> requestServerByNumericalId(ServerListRequest request, int numericalId) {
        return requestServers(request).thenApply(servers -> selectByNumericalId(servers, numericalId));
    }

    private CompletableFuture<List<Server>> requestServers(ServerListRequest request) {
        return requestRunner.call(() -> httpServerReader.listServers(request));
    }

    private static @Nullable Server selectByNumericalId(List<Server> servers, int numericalId) {
        for (Server server : servers) {
            if (server.getNumericalId() == numericalId) {
                return server;
            }
        }
        return null;
    }
}
