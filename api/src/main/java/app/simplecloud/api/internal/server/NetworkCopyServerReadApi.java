package app.simplecloud.api.internal.server;

import app.simplecloud.api.internal.cache.HttpReadCache;
import app.simplecloud.api.internal.networkcopy.NetworkContents;
import app.simplecloud.api.internal.networkcopy.NetworkCopySynchronizer;
import app.simplecloud.api.server.Server;
import app.simplecloud.api.server.ServerQuery;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;

final class NetworkCopyServerReadApi implements InternalServerReadApi {
    private final NetworkCopySynchronizer synchronizer;
    private final HttpReadCache httpCache;

    NetworkCopyServerReadApi(NetworkCopySynchronizer synchronizer, HttpReadCache httpCache) {
        this.synchronizer = synchronizer;
        this.httpCache = httpCache;
    }

    @Override
    public CompletableFuture<Optional<Server>> findServerById(String id) {
        NetworkContents contents = synchronizer.takeSelectedCopy();
        httpCache.markOutdated();
        return CompletableFuture.completedFuture(Optional.ofNullable(contents.findServerById(id)));
    }

    @Override
    public CompletableFuture<Optional<Server>> findServerByNumericalId(String groupName, int numericalId) {
        NetworkContents contents = synchronizer.takeSelectedCopy();
        httpCache.markOutdated();
        ServerQuery query = ServerQuery.create()
                .filterByServerGroupName(groupName)
                .filterByNumericalId(numericalId);
        return CompletableFuture.completedFuture(contents.listServers(query).stream().findFirst());
    }

    @Override
    public CompletableFuture<List<Server>> getServersByGroup(String groupName) {
        NetworkContents contents = synchronizer.takeSelectedCopy();
        httpCache.markOutdated();
        ServerQuery query = ServerQuery.create()
                .filterByServerGroupName(groupName);
        return CompletableFuture.completedFuture(contents.listServers(query));
    }

    @Override
    public CompletableFuture<List<Server>> getAllServers(@Nullable ServerQuery query) {
        NetworkContents contents = synchronizer.takeSelectedCopy();
        httpCache.markOutdated();
        return CompletableFuture.completedFuture(contents.listServers(query));
    }
}
