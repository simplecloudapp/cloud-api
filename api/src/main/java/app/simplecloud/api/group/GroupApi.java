package app.simplecloud.api.group;

import app.simplecloud.api.CloudApiException;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;

/**
 * API for managing server groups.
 *
 * <p>Server groups define templates for server instances, including memory limits,
 * scaling configuration, deployment strategy, and source configuration.
 *
 * <p>The controller can let a local copy of the network answer group lookups and list queries.
 * <ul>
 *   <li>Reads from the copy complete on the caller's thread. If the copy lacks an item, the lookup reports
 *       it as missing without asking the controller. An ID received from another server may appear later.</li>
 *   <li>After a successful group write, the API can wait up to 3 seconds for the copy to catch up
 *       before completing the future. If the wait expires, the copy stops answering until it catches up.</li>
 *   <li>Waiting for that future in an event handler delays later events on the same thread.</li>
 * </ul>
 * A read that starts just as the copy stops answering can fail with {@link CloudApiException.Reason#UNAVAILABLE}.
 * Later reads use HTTP and its usual caches until the copy can answer again.
 * A cached HTTP result can be older than a previous local read or a recent write.
 * Start queue requests always use HTTP.
 */
public interface GroupApi {

    /**
     * Retrieves the current server-start queue for all server groups.
     *
     * @return a CompletableFuture that completes with the aggregated queue state
     */
    CompletableFuture<GroupStartQueue> getServerStartQueue();

    /**
     * Requests one server start for a server group.
     *
     * @param serverGroupId the server group ID
     * @return a CompletableFuture that completes when the start request was accepted
     */
    CompletableFuture<Void> requestServerStart(String serverGroupId);

    /**
     * Requests one server start for the provided group.
     *
     * @param group the target group
     * @return a CompletableFuture that completes when the start request was accepted
     */
    default CompletableFuture<Void> requestServerStart(Group group) {
        return requestServerStart(group.getServerGroupId());
    }

    /**
     * Clears all queued starts for one server group.
     *
     * @param serverGroupId the server group ID
     * @return a CompletableFuture that completes when the queue was cleared
     */
    CompletableFuture<Void> clearServerStartQueue(String serverGroupId);

    /**
     * Clears all queued starts for the provided group.
     *
     * @param group the target group
     * @return a CompletableFuture that completes when the queue was cleared
     */
    default CompletableFuture<Void> clearServerStartQueue(Group group) {
        return clearServerStartQueue(group.getServerGroupId());
    }

    /**
     * Retrieves a server group by its name.
     * A blank name, a comma or NUL (U+0000) anywhere, or whitespace or a control character at either end
     * fails the future with {@link CloudApiException.Reason#INVALID_REQUEST}.
     *
     * @param name the name of the server group
     * @return a CompletableFuture that completes with the group, or fails with a
     * {@link CloudApiException} ({@link CloudApiException.Reason#NOT_FOUND}) if it does not exist
     */
    CompletableFuture<Group> getGroupByName(String name);

    /**
     * Finds a server group by its name.
     * A blank name, a comma or NUL (U+0000) anywhere, or whitespace or a control character at either end
     * fails the future with {@link CloudApiException.Reason#INVALID_REQUEST}.
     *
     * @param name the name of the server group
     * @return a CompletableFuture that completes with the group, or an empty Optional if it does not exist
     */
    CompletableFuture<Optional<Group>> findGroupByName(String name);

    /**
     * Retrieves a server group by its unique identifier.
     *
     * @param id the unique ID of the server group
     * @return a CompletableFuture that completes with the group, or fails with a
     * {@link CloudApiException} ({@link CloudApiException.Reason#NOT_FOUND}) if it does not exist
     */
    CompletableFuture<Group> getGroupById(String id);

    /**
     * Finds a server group by its unique identifier.
     *
     * @param id the unique ID of the server group
     * @return a CompletableFuture that completes with the group, or an empty Optional if it does not exist
     */
    CompletableFuture<Optional<Group>> findGroupById(String id);

    /**
     * Retrieves all server groups, optionally filtered by a query.
     *
     * @param query optional query parameters to filter results (type, tags, sorting, limit)
     * @return a CompletableFuture that completes with a list of matching groups
     */
    CompletableFuture<List<Group>> getAllGroups(@Nullable GroupQuery query);

    /**
     * Retrieves all server groups without any filtering.
     * <p>
     * This is a convenience method that calls {@link #getAllGroups(GroupQuery)} with a null query,
     * returning all available groups without any filters applied.
     *
     * @return a CompletableFuture that completes with a list of all groups
     */
    default CompletableFuture<List<Group>> getAllGroups() {
        return getAllGroups(null);
    }

    /**
     * Creates a new server group.
     *
     * @param request the configuration for the new server group
     * @return a CompletableFuture that completes with the created group
     */
    CompletableFuture<Group> createGroup(CreateGroupRequest request);

    /**
     * Updates an existing server group.
     *
     * @param id      the unique ID of the server group to update
     * @param request the updated configuration (only specified fields will be updated)
     * @return a CompletableFuture that completes with the updated group
     */
    CompletableFuture<Group> updateGroup(String id, UpdateGroupRequest request);

    /**
     * Deletes a server group and its referenced blueprint, if present.
     *
     * <p>Note: This will not stop running servers, but prevents new servers from being created.
     *
     * @param id the unique ID of the server group to delete
     * @return a CompletableFuture that completes when the group and its referenced blueprint are deleted
     */
    CompletableFuture<Void> deleteGroup(String id);

    /**
     * Updates group properties by merging with existing properties (deep merge).
     *
     * @param id the unique ID of the server group
     * @param properties the properties to merge
     * @return a CompletableFuture that completes with the updated properties
     */
    CompletableFuture<Map<String, Object>> updateGroupProperties(String id, Map<String, Object> properties);

    /**
     * Updates a single group property by merging it with existing properties.
     *
     * @param id the unique ID of the server group
     * @param key the property key to update
     * @param value the property value to set
     * @return a CompletableFuture that completes with the updated properties
     */
    default CompletableFuture<Map<String, Object>> updateGroupProperty(String id, String key, Object value) {
        return updateGroupProperties(id, Map.of(key, value));
    }

    /**
     * Deletes specific property keys from a server group.
     *
     * @param id the unique ID of the server group
     * @param keys the property keys to delete
     * @return a CompletableFuture that completes with the remaining properties
     */
    CompletableFuture<Map<String, Object>> deleteGroupProperties(String id, List<String> keys);

    /**
     * Deletes a single property key from a server group.
     *
     * @param id the unique ID of the server group
     * @param key the property key to delete
     * @return a CompletableFuture that completes with the remaining properties
     */
    default CompletableFuture<Map<String, Object>> deleteGroupProperty(String id, String key) {
        return deleteGroupProperties(id, List.of(key));
    }
}
