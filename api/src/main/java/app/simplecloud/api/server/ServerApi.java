package app.simplecloud.api.server;

import app.simplecloud.api.CloudApiException;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;

/**
 * API for managing server instances.
 *
 * <p>Provides methods to query running servers and stop/update server instances.
 *
 * <p>The controller can let a local copy of the network answer server lookups and list queries.
 * <ul>
 *   <li>Reads from the copy complete on the caller's thread. If the copy lacks an item, the lookup reports
 *       it as missing without asking the controller. An ID received from another server may appear later.</li>
 *   <li>Player counts, CPU usage and memory usage normally refresh every 5 seconds. A missed update
 *       can leave older values in the copy.</li>
 *   <li>After a successful server write, the API can wait up to 3 seconds for the copy to catch up
 *       before completing the future. If the wait expires, the copy stops answering until it catches up.</li>
 *   <li>Waiting for that future in an event handler delays later events on the same thread.</li>
 * </ul>
 * A read that starts just as the copy stops answering can fail with {@link CloudApiException.Reason#UNAVAILABLE}.
 * Later reads use HTTP and its usual caches until the copy can answer again.
 * A cached HTTP result can be older than a previous local read or a recent write.
 */
public interface ServerApi {

    /**
     * Retrieves a server by its unique identifier.
     *
     * @param id the unique server ID
     * @return a CompletableFuture that completes with the server, or fails with a
     * {@link CloudApiException} ({@link CloudApiException.Reason#NOT_FOUND}) if it does not exist
     */
    CompletableFuture<Server> getServerById(String id);

    /**
     * Finds a server by its unique identifier.
     *
     * @param id the unique server ID
     * @return a CompletableFuture that completes with the server, or an empty Optional if it does not exist
     */
    CompletableFuture<Optional<Server>> findServerById(String id);

    /**
     * Retrieves a server by its numerical ID.
     * A blank group name, a comma or NUL (U+0000) anywhere, or whitespace or a control character at either end
     * fails the future with {@link CloudApiException.Reason#INVALID_REQUEST}.
     *
     * @param groupName the name of the server group
     * @param numericalId the numerical server ID
     * @return a CompletableFuture that completes with the server, or fails with a
     * {@link CloudApiException} ({@link CloudApiException.Reason#NOT_FOUND}) if it does not exist
     */
    CompletableFuture<Server> getServerByNumericalId(String groupName, int numericalId);

    /**
     * Finds a server by its numerical ID.
     * A blank group name, a comma or NUL (U+0000) anywhere, or whitespace or a control character at either end
     * fails the future with {@link CloudApiException.Reason#INVALID_REQUEST}.
     *
     * @param groupName the name of the server group
     * @param numericalId the numerical server ID
     * @return a CompletableFuture that completes with the server, or an empty Optional if it does not exist
     */
    CompletableFuture<Optional<Server>> findServerByNumericalId(String groupName, int numericalId);

    /**
     * Retrieves all servers belonging to a specific group.
     * A blank group name, a comma or NUL (U+0000) anywhere, or whitespace or a control character at either end
     * fails the future with {@link CloudApiException.Reason#INVALID_REQUEST}.
     *
     * @param groupName the name of the server group
     * @return a CompletableFuture that completes with a list of servers in the specified group
     */
    CompletableFuture<List<Server>> getServersByGroup(String groupName);

    /**
     * Retrieves all servers, optionally filtered by a query.
     *
     * @param query optional query parameters to filter results (group, host, state, sorting, limit)
     * @return a CompletableFuture that completes with a list of matching servers
     */
    CompletableFuture<List<Server>> getAllServers(@Nullable ServerQuery query);

    /**
     * Retrieves all servers without any filters.
     *
     * @return a CompletableFuture that completes with a list of all servers
     */
    default CompletableFuture<List<Server>> getAllServers() {
        return getAllServers(null);
    }

    /**
     * Stops a running server.
     *
     * @param id the unique ID of the server to stop
     * @return a CompletableFuture that completes when the server stop is initiated
     */
    CompletableFuture<Void> stopServer(String id);

    /**
     * Updates an existing server instance.
     *
     * @param id the unique ID of the server to update
     * @param request the update request containing fields to update
     * @return a CompletableFuture that completes with the updated Server instance
     */
    CompletableFuture<Server> updateServer(String id, UpdateServerRequest request);

    /**
     * Retrieves the current server instance using the SIMPLECLOUD_UNIQUE_ID environment variable.
     *
     * @return a CompletableFuture that completes with the current server, or fails if not found
     */
    CompletableFuture<Server> getCurrentServer();

    /**
     * Updates server properties by merging with existing properties (deep merge).
     *
     * @param id the unique ID of the server
     * @param properties the properties to merge
     * @return a CompletableFuture that completes with the updated properties
     */
    CompletableFuture<Map<String, Object>> updateServerProperties(String id, Map<String, Object> properties);

    /**
     * Updates a single server property by merging it with existing properties.
     *
     * @param id the unique ID of the server
     * @param key the property key to update
     * @param value the property value to set
     * @return a CompletableFuture that completes with the updated properties
     */
    default CompletableFuture<Map<String, Object>> updateServerProperty(String id, String key, Object value) {
        return updateServerProperties(id, Map.of(key, value));
    }

    /**
     * Deletes specific property keys from a server.
     *
     * @param id the unique ID of the server
     * @param keys the property keys to delete
     * @return a CompletableFuture that completes with the remaining properties
     */
    CompletableFuture<Map<String, Object>> deleteServerProperties(String id, List<String> keys);

    /**
     * Deletes a single property key from a server.
     *
     * @param id the unique ID of the server
     * @param key the property key to delete
     * @return a CompletableFuture that completes with the remaining properties
     */
    default CompletableFuture<Map<String, Object>> deleteServerProperty(String id, String key) {
        return deleteServerProperties(id, List.of(key));
    }
}
