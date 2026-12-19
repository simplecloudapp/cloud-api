package app.simplecloud.api.internal.group;

import app.simplecloud.api.group.Group;

import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;

/**
 * The group reads of {@link app.simplecloud.api.group.GroupApi}, answered either over HTTP or from the network copy.
 * Both answer the same way: the same matches, in the Controller's order, newest first. Callers check ids, names and
 * filters first.
 */
interface InternalGroupReadApi {

    /**
     * @param id a UUID in the standard form
     */
    CompletableFuture<Optional<Group>> findGroupById(String id);

    CompletableFuture<Optional<Group>> findGroupByName(String name);

    CompletableFuture<List<Group>> findGroups(GroupFilter filter);
}
