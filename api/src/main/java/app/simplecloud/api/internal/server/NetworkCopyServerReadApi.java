package app.simplecloud.api.internal.server;

import app.simplecloud.api.internal.networkcopy.NetworkCopyReader;
import app.simplecloud.api.server.Server;
import app.simplecloud.api.server.ServerQuery;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;

final class NetworkCopyServerReadApi implements InternalServerReadApi {
    private final NetworkCopyReader copyReader;

    NetworkCopyServerReadApi(NetworkCopyReader copyReader) {
        this.copyReader = copyReader;
    }

    @Override
    public CompletableFuture<Optional<Server>> findServerById(String id) {
        return copyReader.getReadableContents()
                .thenApply(contents -> Optional.ofNullable(contents.findServerById(id)));
    }

    @Override
    public CompletableFuture<Optional<Server>> findServerByNumericalId(String groupName, int numericalId) {
        return copyReader.getReadableContents()
                .thenApply(contents -> Optional.ofNullable(contents.findServerByNumericalId(groupName, numericalId)));
    }

    @Override
    public CompletableFuture<List<Server>> getServersByGroup(String groupName) {
        ServerQuery query = ServerQuery.create()
                .filterByServerGroupName(groupName);
        return getAllServers(query);
    }

    @Override
    public CompletableFuture<List<Server>> getAllServers(@Nullable ServerQuery query) {
        return copyReader.getReadableContents()
                .thenApply(contents -> contents.listServers(query));
    }
}
