package app.simplecloud.api.internal.group;

import app.simplecloud.api.group.Group;
import app.simplecloud.api.group.GroupQuery;
import app.simplecloud.api.internal.cache.HttpReadCache;
import app.simplecloud.api.internal.networkcopy.NetworkContents;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;

final class NetworkCopyGroupReadApi {
    private final HttpReadCache httpCache;

    NetworkCopyGroupReadApi(HttpReadCache httpCache) {
        this.httpCache = httpCache;
    }

    CompletableFuture<Optional<Group>> findGroupByName(NetworkContents contents, String name) {
        httpCache.markOutdated();
        return CompletableFuture.completedFuture(Optional.ofNullable(contents.findGroupByName(name)));
    }

    CompletableFuture<Optional<Group>> findGroupById(NetworkContents contents, String id) {
        httpCache.markOutdated();
        return CompletableFuture.completedFuture(Optional.ofNullable(contents.findGroupById(id)));
    }

    CompletableFuture<List<Group>> getAllGroups(NetworkContents contents, @Nullable GroupQuery query) {
        httpCache.markOutdated();
        return CompletableFuture.completedFuture(contents.listGroups(query));
    }
}
