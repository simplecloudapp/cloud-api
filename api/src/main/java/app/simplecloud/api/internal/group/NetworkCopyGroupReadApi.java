package app.simplecloud.api.internal.group;

import app.simplecloud.api.group.Group;
import app.simplecloud.api.group.GroupQuery;
import app.simplecloud.api.internal.cache.HttpReadCache;
import app.simplecloud.api.internal.networkcopy.NetworkCopySynchronizer;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;

final class NetworkCopyGroupReadApi implements InternalGroupReadApi {
    private final NetworkCopySynchronizer synchronizer;
    private final HttpReadCache httpCache;

    NetworkCopyGroupReadApi(NetworkCopySynchronizer synchronizer, HttpReadCache httpCache) {
        this.synchronizer = synchronizer;
        this.httpCache = httpCache;
    }

    @Override
    public CompletableFuture<Optional<Group>> findGroupByName(String name) {
        httpCache.markOutdated();
        return synchronizer.getReadableContents()
                .thenApply(contents -> Optional.ofNullable(contents.findGroupByName(name)));
    }

    @Override
    public CompletableFuture<Optional<Group>> findGroupById(String id) {
        httpCache.markOutdated();
        return synchronizer.getReadableContents()
                .thenApply(contents -> Optional.ofNullable(contents.findGroupById(id)));
    }

    @Override
    public CompletableFuture<List<Group>> getAllGroups(@Nullable GroupQuery query) {
        httpCache.markOutdated();
        return synchronizer.getReadableContents()
                .thenApply(contents -> contents.listGroups(query));
    }
}
