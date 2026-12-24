package app.simplecloud.api.internal.group;

import app.simplecloud.api.cache.QueryCache;
import app.simplecloud.api.group.Group;
import app.simplecloud.api.internal.cache.GroupCacheKeys;
import app.simplecloud.api.internal.networkcopy.NetworkContents;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;

/**
 * Reads groups from the network copy. Filters like the controller.
 *
 * <p>Each read drops the cached answer to the same query. Otherwise callers could go back to that older answer
 * when the copy stops answering.
 */
final class CopiedGroupReader implements GroupReader {

    private final NetworkContents contents;
    private final QueryCache cache;

    CopiedGroupReader(NetworkContents contents, QueryCache cache) {
        this.contents = contents;
        this.cache = cache;
    }

    @Override
    public CompletableFuture<Optional<Group>> findGroupById(String id) {
        cache.invalidate(GroupCacheKeys.createIdKey(id));
        Group group = contents.findGroup(id);
        return CompletableFuture.completedFuture(Optional.ofNullable(group));
    }

    @Override
    public CompletableFuture<Optional<Group>> findGroupByName(String name) {
        cache.invalidate(GroupCacheKeys.createNameKey(name));
        for (Group group : contents.listGroups()) {
            if (group.getName().equals(name)) {
                return CompletableFuture.completedFuture(Optional.of(group));
            }
        }
        return CompletableFuture.completedFuture(Optional.empty());
    }

    @Override
    public CompletableFuture<List<Group>> listGroups(GroupListRequest request) {
        cache.invalidate(request.cacheKey());
        List<Group> groups = new ArrayList<>();
        for (Group group : contents.listGroups()) {
            if (isFull(groups, request)) {
                break;
            }
            if (matches(group, request)) {
                groups.add(group);
            }
        }
        return CompletableFuture.completedFuture(groups);
    }

    private static boolean matches(Group group, GroupListRequest request) {
        boolean allowsType = request.type() == null || group.getType() == request.type();
        boolean allowsTag = request.tag() == null || group.getTags().contains(request.tag());
        return allowsType && allowsTag;
    }

    private static boolean isFull(List<Group> groups, GroupListRequest request) {
        return request.limit() != null && groups.size() >= request.limit();
    }
}
