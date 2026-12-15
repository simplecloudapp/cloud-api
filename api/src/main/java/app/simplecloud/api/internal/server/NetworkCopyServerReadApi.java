package app.simplecloud.api.internal.server;

import app.simplecloud.api.internal.cache.HttpReadCache;
import app.simplecloud.api.internal.networkcopy.NetworkContents;
import app.simplecloud.api.server.Server;
import app.simplecloud.api.server.ServerQuery;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;

final class NetworkCopyServerReadApi {
    private final HttpReadCache httpCache;

    NetworkCopyServerReadApi(HttpReadCache httpCache) {
        this.httpCache = httpCache;
    }

    CompletableFuture<Optional<Server>> findServerById(NetworkContents contents, String id) {
        httpCache.markOutdated();
        return CompletableFuture.completedFuture(Optional.ofNullable(contents.findServerById(id)));
    }

    CompletableFuture<Optional<Server>> findServerByNumericalId(NetworkContents contents, String groupName, int numericalId) {
        httpCache.markOutdated();
        ServerQuery query = ServerQuery.create()
                .filterByServerGroupName(groupName)
                .filterByNumericalId(numericalId);
        return CompletableFuture.completedFuture(contents.listServers(query).stream().findFirst());
    }

    CompletableFuture<List<Server>> getServersByGroup(NetworkContents contents, String groupName) {
        httpCache.markOutdated();
        ServerQuery query = ServerQuery.create()
                .filterByServerGroupName(groupName);
        return CompletableFuture.completedFuture(contents.listServers(query));
    }

    CompletableFuture<List<Server>> getAllServers(NetworkContents contents, @Nullable ServerQuery query) {
        httpCache.markOutdated();
        return CompletableFuture.completedFuture(contents.listServers(query));
    }
}
