package app.simplecloud.api.internal.group;

import app.simplecloud.api.group.Group;
import app.simplecloud.api.group.GroupQuery;
import app.simplecloud.api.internal.networkcopy.NetworkCopyReader;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;

final class NetworkCopyGroupReadApi implements InternalGroupReadApi {
    private final NetworkCopyReader copyReader;

    NetworkCopyGroupReadApi(NetworkCopyReader copyReader) {
        this.copyReader = copyReader;
    }

    @Override
    public CompletableFuture<Optional<Group>> findGroupByName(String name) {
        return copyReader.getReadableContents()
                .thenApply(contents -> Optional.ofNullable(contents.findGroupByName(name)));
    }

    @Override
    public CompletableFuture<Optional<Group>> findGroupById(String id) {
        return copyReader.getReadableContents()
                .thenApply(contents -> Optional.ofNullable(contents.findGroupById(id)));
    }

    @Override
    public CompletableFuture<List<Group>> getAllGroups(@Nullable GroupQuery query) {
        return copyReader.getReadableContents()
                .thenApply(contents -> contents.listGroups(query));
    }
}
