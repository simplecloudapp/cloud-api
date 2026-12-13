package app.simplecloud.api.internal.server;

import app.simplecloud.api.internal.networkcopy.NetworkContents;
import app.simplecloud.api.server.Server;
import app.simplecloud.api.server.ServerQuery;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;

/**
 * A lookup that finds nothing in the copy ends there, even if the caller learned the ID from another server.
 */
final class NetworkCopyServerReadApi implements InternalServerReadApi {
    private final NetworkContents contents;

    NetworkCopyServerReadApi(NetworkContents contents) {
        this.contents = contents;
    }

    @Override
    public CompletableFuture<Optional<Server>> findServerById(String id) {
        return CompletableFuture.completedFuture(Optional.ofNullable(contents.findServerById(id)));
    }

    @Override
    public CompletableFuture<Optional<Server>> findServerByNumericalId(String groupName, int numericalId) {
        ServerQuery query = ServerQuery.create()
                .filterByServerGroupName(groupName)
                .filterByNumericalId(numericalId);
        return CompletableFuture.completedFuture(contents.listServers(query).stream().findFirst());
    }

    @Override
    public CompletableFuture<List<Server>> getServersByGroup(String groupName) {
        ServerQuery query = ServerQuery.create()
                .filterByServerGroupName(groupName);
        return CompletableFuture.completedFuture(contents.listServers(query));
    }

    @Override
    public CompletableFuture<List<Server>> getAllServers(@Nullable ServerQuery query) {
        return CompletableFuture.completedFuture(contents.listServers(query));
    }
}
