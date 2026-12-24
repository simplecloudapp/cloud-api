package app.simplecloud.api.internal.group;

import app.simplecloud.api.group.Group;

import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;

interface GroupReader {

    CompletableFuture<Optional<Group>> findGroupById(String id);

    CompletableFuture<Optional<Group>> findGroupByName(String name);

    CompletableFuture<List<Group>> listGroups(GroupListRequest request);
}
