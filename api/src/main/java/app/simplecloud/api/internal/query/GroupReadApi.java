package app.simplecloud.api.internal.query;

import app.simplecloud.api.group.Group;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;

public interface GroupReadApi {
    CompletableFuture<Optional<Group>> findGroupByName(String name);

    CompletableFuture<Optional<Group>> findGroupById(String id);

    CompletableFuture<List<Group>> listGroups(@Nullable GroupFilters filters);
}
