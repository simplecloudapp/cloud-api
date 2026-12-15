package app.simplecloud.api.internal.server;

import app.simplecloud.api.internal.networkcopy.NetworkCopySynchronizer;
import app.simplecloud.api.server.Server;
import app.simplecloud.api.server.ServerQuery;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;

final class NetworkCopyServerReadApi implements InternalServerReadApi {
    private final NetworkCopySynchronizer synchronizer;

    NetworkCopyServerReadApi(NetworkCopySynchronizer synchronizer) {
        this.synchronizer = synchronizer;
    }

    @Override
    public CompletableFuture<Optional<Server>> findServerById(String id) {
        return synchronizer.getReadableContents()
                .thenApply(contents -> Optional.ofNullable(contents.findServerById(id)));
    }

    @Override
    public CompletableFuture<Optional<Server>> findServerByNumericalId(String groupName, int numericalId) {
        ServerQuery query = ServerQuery.create()
                .filterByServerGroupName(groupName)
                .filterByNumericalId(numericalId);
        return synchronizer.getReadableContents()
                .thenApply(contents -> contents.listServers(query).stream().findFirst());
    }

    @Override
    public CompletableFuture<List<Server>> getServersByGroup(String groupName) {
        ServerQuery query = ServerQuery.create()
                .filterByServerGroupName(groupName);
        return synchronizer.getReadableContents()
                .thenApply(contents -> contents.listServers(query));
    }

    @Override
    public CompletableFuture<List<Server>> getAllServers(@Nullable ServerQuery query) {
        return synchronizer.getReadableContents()
                .thenApply(contents -> contents.listServers(query));
    }
}
