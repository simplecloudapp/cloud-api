package app.simplecloud.api.internal.group;

import app.simplecloud.api.group.Group;
import app.simplecloud.api.internal.networkcopy.CopiedGroup;
import app.simplecloud.api.internal.networkcopy.NetworkCopy;
import app.simplecloud.api.internal.networkcopy.NetworkCopySynchronizer;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;

/**
 * Reads groups from the network copy, with the filters and order of the Controller's group list.
 */
final class LocalGroupReadApi implements InternalGroupReadApi {

    private final NetworkCopySynchronizer networkCopySynchronizer;

    LocalGroupReadApi(NetworkCopySynchronizer networkCopySynchronizer) {
        this.networkCopySynchronizer = networkCopySynchronizer;
    }

    @Override
    public CompletableFuture<Optional<Group>> findGroupById(String id) {
        return networkCopySynchronizer.getAnsweringCopy().thenApply(copy -> copy.findGroup(id).map(Group.class::cast));
    }

    @Override
    public CompletableFuture<Optional<Group>> findGroupByName(String name) {
        return networkCopySynchronizer.getAnsweringCopy().thenApply(copy -> copy.groups().stream()
                .filter(group -> group.getName().equals(name))
                .<Group>map(Group.class::cast)
                .findFirst());
    }

    @Override
    public CompletableFuture<List<Group>> findGroups(GroupFilter filter) {
        return networkCopySynchronizer.getAnsweringCopy().thenApply(copy -> findMatches(copy, filter));
    }

    private static List<Group> findMatches(NetworkCopy copy, GroupFilter filter) {
        List<Group> matches = new ArrayList<>();
        for (CopiedGroup group : copy.groups()) {
            if (filter.limit() != null && matches.size() == filter.limit()) {
                break;
            }
            if (matches(group, filter)) {
                matches.add(group);
            }
        }
        return Collections.unmodifiableList(matches);
    }

    private static boolean matches(CopiedGroup group, GroupFilter filter) {
        if (filter.type() != null && group.getType() != filter.type()) {
            return false;
        }
        if (filter.tag() != null && !group.getTags().contains(filter.tag())) {
            return false;
        }
        return true;
    }
}
