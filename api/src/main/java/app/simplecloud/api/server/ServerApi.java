package app.simplecloud.api.server;

import app.simplecloud.api.CloudApiException;
import app.simplecloud.api.workflow.ServerWorkflowResult;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;

/**
 * Reads, updates and stops the servers of the network.
 */
public interface ServerApi {

    /**
     * Returns a server by its ID.
     *
     * @param id the unique server ID
     * @return a CompletableFuture that completes with the server, or fails with a
     * {@link CloudApiException} ({@link CloudApiException.Reason#NOT_FOUND}) if it does not exist
     */
    CompletableFuture<Server> getServerById(String id);

    /**
     * Finds a server by its ID.
     *
     * @param id the unique server ID
     * @return a CompletableFuture that completes with the server, or an empty Optional if it does not exist
     */
    CompletableFuture<Optional<Server>> findServerById(String id);

    /**
     * Returns a server by its numerical ID, such as the 2 in {@code lobby-2}.
     *
     * @param groupName the name of the group or persistent server
     * @param numericalId the numerical server ID
     * @return a CompletableFuture that completes with the server, or fails with a
     * {@link CloudApiException} ({@link CloudApiException.Reason#NOT_FOUND}) if it does not exist
     */
    CompletableFuture<Server> getServerByNumericalId(String groupName, int numericalId);

    /**
     * Finds a server by its numerical ID, such as the 2 in {@code lobby-2}.
     *
     * @param groupName the name of the group or persistent server
     * @param numericalId the numerical server ID
     * @return a CompletableFuture that completes with the server, or an empty Optional if it does not exist
     */
    CompletableFuture<Optional<Server>> findServerByNumericalId(String groupName, int numericalId);

    /**
     * Returns the servers of a group or persistent server.
     *
     * @param groupName the name of the group or persistent server, case-sensitive
     * @return a CompletableFuture that completes with the servers
     */
    CompletableFuture<List<Server>> getServersByGroup(String groupName);

    /**
     * Gets a server by its cloud name: {@code <group>-<number>} for a group server, such as {@code lobby-1}, or
     * the name of a persistent server.
     *
     * @param name the cloud name of the server
     * @return a future containing the server, failing with {@code NOT_FOUND} if no running server has that name
     */
    CompletableFuture<Server> getServerByName(String name);

    /**
     * Finds a server by its cloud name: {@code <group>-<number>} for a group server, such as {@code lobby-1}, or
     * the name of a persistent server.
     *
     * @param name the cloud name of the server
     * @return a future containing the server, or empty if no running server has that name
     */
    CompletableFuture<Optional<Server>> findServerByName(String name);

    /**
     * Returns the servers that match a query.
     *
     * @param query the filters and sorting
     * @return a CompletableFuture that completes with a list of matching servers
     */
    CompletableFuture<List<Server>> getAllServers(@Nullable ServerQuery query);

    /**
     * Returns all servers.
     *
     * @return a CompletableFuture that completes with a list of all servers
     */
    default CompletableFuture<List<Server>> getAllServers() {
        return getAllServers(null);
    }

    /**
     * Stops a server. If its group then has fewer servers than its scaling needs, the controller starts a new one.
     *
     * @param id the unique ID of the server to stop
     * @return a CompletableFuture that completes when the controller accepted the stop
     */
    CompletableFuture<Void> stopServer(String id);

    /**
     * Sends a console command to a server.
     *
     * @param id      the unique ID of the server
     * @param command the command to run, without a leading slash
     * @return a CompletableFuture that completes when the controller accepted the command
     */
    CompletableFuture<Void> sendCommand(String id, String command);

    /**
     * Runs a manual workflow on a server.
     *
     * @param id         the unique ID of the server
     * @param workflowId the workflow to run, for example {@code default/backup}
     * @return a CompletableFuture that completes with the workflow result; a failed workflow completes normally
     * with {@link ServerWorkflowResult#success()} set to false
     */
    CompletableFuture<ServerWorkflowResult> executeWorkflow(String id, String workflowId);

    /**
     * Updates a server.
     *
     * @param id the unique ID of the server to update
     * @param request the fields to change
     * @return a CompletableFuture that completes with the updated server
     */
    CompletableFuture<Server> updateServer(String id, UpdateServerRequest request);

    /**
     * Returns the server this code runs on, found by the {@code SIMPLECLOUD_UNIQUE_ID} environment variable.
     *
     * @return a CompletableFuture that completes with the server, or fails with an {@link IllegalStateException}
     *     outside of a cloud server
     */
    CompletableFuture<Server> getCurrentServer();

    /**
     * Updates the server this code is running on.
     *
     * @param request the fields to change
     * @return a future containing the updated server
     */
    CompletableFuture<Server> updateCurrentServer(UpdateServerRequest request);

    /**
     * Sets the state of the server this code is running on, for example {@link ServerState#INGAME} when a round
     * starts.
     *
     * @param state the new state
     * @return a future containing the updated server
     */
    default CompletableFuture<Server> setCurrentServerState(ServerState state) {
        return updateCurrentServer(UpdateServerRequest.builder().state(state).build());
    }

    /**
     * Merges properties into the current ones. Nested maps are merged too.
     *
     * @param id the unique ID of the server
     * @param properties the properties to merge
     * @return a CompletableFuture that completes with the updated properties
     */
    CompletableFuture<Map<String, Object>> updateServerProperties(String id, Map<String, Object> properties);

    /**
     * Replaces all server properties with the given properties.
     *
     * @param id the unique ID of the server
     * @param properties the new properties
     * @return a CompletableFuture that completes with the stored properties
     */
    CompletableFuture<Map<String, Object>> setServerProperties(String id, Map<String, Object> properties);

    /**
     * Sets one property and keeps the others.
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
     * Removes properties from a server.
     *
     * @param id the unique ID of the server
     * @param keys the property keys to delete
     * @return a CompletableFuture that completes with the remaining properties
     */
    CompletableFuture<Map<String, Object>> deleteServerProperties(String id, List<String> keys);

    /**
     * Removes one property from a server.
     *
     * @param id the unique ID of the server
     * @param key the property key to delete
     * @return a CompletableFuture that completes with the remaining properties
     */
    default CompletableFuture<Map<String, Object>> deleteServerProperty(String id, String key) {
        return deleteServerProperties(id, List.of(key));
    }
}
