package app.simplecloud.api.internal.server;

import app.simplecloud.api.internal.networkcopy.NetworkCopy;
import app.simplecloud.api.internal.query.ServerFilters;
import app.simplecloud.api.server.Server;
import app.simplecloud.api.server.ServerQuery;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;

final class NetworkCopyServerReadApi implements InternalServerReadApi {
    private final NetworkCopy networkCopy;

    NetworkCopyServerReadApi(NetworkCopy networkCopy) {
        this.networkCopy = networkCopy;
    }

    @Override
    public CompletableFuture<Optional<Server>> findServerById(String id) {
        return networkCopy.getReadableContents()
                .thenApply(contents -> Optional.ofNullable(contents.findServerById(id)));
    }

    @Override
    public CompletableFuture<Optional<Server>> findServerByNumericalId(String groupName, int numericalId) {
        return networkCopy.getReadableContents()
                .thenApply(contents -> Optional.ofNullable(contents.findServerByNumericalId(groupName, numericalId)));
    }

    @Override
    public CompletableFuture<List<Server>> getServersByGroup(String groupName) {
        ServerQuery query = ServerQuery.create()
                .filterByServerGroupName(groupName);
        return getAllServers(ServerFilters.copyOf(query));
    }

    @Override
    public CompletableFuture<List<Server>> getAllServers(@Nullable ServerFilters filters) {
        return networkCopy.getReadableContents()
                .thenApply(contents -> contents.listServers(filters));
    }
}
