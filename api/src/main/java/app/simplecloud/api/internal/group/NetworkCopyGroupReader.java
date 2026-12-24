package app.simplecloud.api.internal.group;

import app.simplecloud.api.group.Group;
import app.simplecloud.api.internal.networkcopy.NetworkContents;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;

/** Reads groups from the network copy. Filters like the controller. */
final class NetworkCopyGroupReader implements GroupReader {

    private final NetworkContents contents;

    NetworkCopyGroupReader(NetworkContents contents) {
        this.contents = contents;
    }

    @Override
    public CompletableFuture<Optional<Group>> findGroupById(String id) {
        Group group = contents.findGroup(id);
        return CompletableFuture.completedFuture(Optional.ofNullable(group));
    }

    @Override
    public CompletableFuture<Optional<Group>> findGroupByName(String name) {
        for (Group group : contents.getGroups()) {
            if (group.getName().equals(name)) {
                return CompletableFuture.completedFuture(Optional.of(group));
            }
        }
        return CompletableFuture.completedFuture(Optional.empty());
    }

    @Override
    public CompletableFuture<List<Group>> listGroups(GroupListRequest request) {
        List<Group> groups = new ArrayList<>();
        for (Group group : contents.getGroups()) {
            if (hasReachedLimit(groups, request)) {
                break;
            }
            if (matches(group, request)) {
                groups.add(group);
            }
        }
        return CompletableFuture.completedFuture(Collections.unmodifiableList(groups));
    }

    private static boolean matches(Group group, GroupListRequest request) {
        boolean allowsType = request.type() == null || group.getType() == request.type();
        boolean allowsTag = request.tag() == null || group.getTags().contains(request.tag());
        return allowsType && allowsTag;
    }

    private static boolean hasReachedLimit(List<Group> groups, GroupListRequest request) {
        return request.limit() != null && groups.size() >= request.limit();
    }
}
