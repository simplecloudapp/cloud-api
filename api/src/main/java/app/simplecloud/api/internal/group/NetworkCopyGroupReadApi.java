package app.simplecloud.api.internal.group;

import app.simplecloud.api.group.Group;
import app.simplecloud.api.group.GroupQuery;
import app.simplecloud.api.internal.networkcopy.NetworkContents;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;

/**
 * A lookup that finds nothing in the copy ends there, even if the caller learned the ID from another server.
 */
final class NetworkCopyGroupReadApi implements InternalGroupReadApi {
    private final NetworkContents contents;

    NetworkCopyGroupReadApi(NetworkContents contents) {
        this.contents = contents;
    }

    @Override
    public CompletableFuture<Optional<Group>> findGroupByName(String name) {
        return CompletableFuture.completedFuture(Optional.ofNullable(contents.findGroupByName(name)));
    }

    @Override
    public CompletableFuture<Optional<Group>> findGroupById(String id) {
        return CompletableFuture.completedFuture(Optional.ofNullable(contents.findGroupById(id)));
    }

    @Override
    public CompletableFuture<List<Group>> getAllGroups(@Nullable GroupQuery query) {
        return CompletableFuture.completedFuture(contents.listGroups(query));
    }
}
