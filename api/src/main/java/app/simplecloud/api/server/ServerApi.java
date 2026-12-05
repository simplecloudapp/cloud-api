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
 * <p>While the controller lets this client keep a local copy of the network, that copy answers the reads:
 * <ul>
 *   <li>A read the copy answers completes at once, on the caller's thread.</li>
 *   <li>A lookup the copy answers does not ask the controller. What the copy lacks does not exist for this client,
 *       so such a lookup finds nothing.</li>
 *   <li>An id learned elsewhere, for example from another server in a plugin message, can be missing from the
 *       copy for a moment. A lookup then finds nothing. Wait for the server's event, or try again.</li>
 *   <li>Player counts, CPU usage and memory usage from the copy can be up to 5 seconds old.</li>
 *   <li>A write's future completes once the local copy holds the write, or after 3 seconds. Reads after that are
 *       still correct: until the copy holds the write, they go to the controller.</li>
 *   <li>An event handler that waits for such a future delays the later events of its kind, because they reach
 *       their handlers one after another on one thread.</li>
 * </ul>
 * While the copy does not answer, for example during a NATS reconnect, reads go to the controller over HTTP.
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
     * Retrieves a server by its numerical ID. A blank group name, or one with a comma or with whitespace or a
     * control character at its start or end, fails the future with {@link CloudApiException.Reason#INVALID_REQUEST}.
     *
     * @param groupName the name of the server group
     * @param numericalId the numerical server ID
     * @return a CompletableFuture that completes with the server, or fails with a
     * {@link CloudApiException} ({@link CloudApiException.Reason#NOT_FOUND}) if it does not exist
     */
    CompletableFuture<Server> getServerByNumericalId(String groupName, int numericalId);

    /**
     * Finds a server by its numerical ID. A blank group name, or one with a comma or with whitespace or a control
     * character at its start or end, fails the future with {@link CloudApiException.Reason#INVALID_REQUEST}.
     *
     * @param groupName the name of the server group
     * @param numericalId the numerical server ID
     * @return a CompletableFuture that completes with the server, or an empty Optional if it does not exist
     */
    CompletableFuture<Optional<Server>> findServerByNumericalId(String groupName, int numericalId);

    /**
     * Retrieves all servers belonging to a specific group. A blank group name, or one with a comma or with whitespace
     * or a control character at its start or end, fails the future with
     * {@link CloudApiException.Reason#INVALID_REQUEST}.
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
