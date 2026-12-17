package app.simplecloud.api.internal.group;

import app.simplecloud.api.group.Group;
import app.simplecloud.api.internal.networkcopy.NetworkCopy;
import app.simplecloud.api.internal.query.GroupFilters;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;

final class NetworkCopyGroupReadApi implements InternalGroupReadApi {
    private final NetworkCopy networkCopy;

    NetworkCopyGroupReadApi(NetworkCopy networkCopy) {
        this.networkCopy = networkCopy;
    }

    @Override
    public CompletableFuture<Optional<Group>> findGroupByName(String name) {
        return networkCopy.getReadableContents()
                .thenApply(contents -> Optional.ofNullable(contents.findGroupByName(name)));
    }

    @Override
    public CompletableFuture<Optional<Group>> findGroupById(String id) {
        return networkCopy.getReadableContents()
                .thenApply(contents -> Optional.ofNullable(contents.findGroupById(id)));
    }

    @Override
    public CompletableFuture<List<Group>> getAllGroups(@Nullable GroupFilters filters) {
        return networkCopy.getReadableContents()
                .thenApply(contents -> contents.listGroups(filters));
    }
}
