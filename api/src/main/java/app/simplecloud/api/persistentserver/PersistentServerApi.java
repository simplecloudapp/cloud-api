package app.simplecloud.api.persistentserver;

import app.simplecloud.api.CloudApiException;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;

/**
 * API for managing persistent servers.
 *
 * <p>Persistent servers are long-lived server instances that maintain state across restarts.
 * Unlike servers spawned from a group, persistent servers don't have scaling or deployment
 * configuration - they are single instances that run on a specific host.
 *
 * <p>While the controller lets this client keep a local copy of the network, that copy answers the reads:
 * <ul>
 *   <li>A read the copy answers completes at once, on the caller's thread.</li>
 *   <li>A lookup the copy answers does not ask the controller. What the copy lacks does not exist for this client,
 *       so such a lookup finds nothing.</li>
 *   <li>An id learned elsewhere, for example from another server in a plugin message, can be missing from the
 *       copy for a moment. A lookup then finds nothing. Wait for the persistent server's event, or try again.</li>
 *   <li>Player counts from the copy can be up to 5 seconds old.</li>
 *   <li>A write's future completes once the local copy holds the write, or after 3 seconds. Reads after that are
 *       still correct: until the copy holds the write, they go to the controller.</li>
 *   <li>An event handler that waits for such a future delays the later events of its kind, because they reach
 *       their handlers one after another on one thread.</li>
 * </ul>
 * While the copy does not answer, for example during a NATS reconnect, reads go to the controller over HTTP.
 */
public interface PersistentServerApi {

    /**
     * Retrieves a persistent server by its unique identifier.
     *
     * @param id the unique ID of the persistent server
     * @return a CompletableFuture that completes with the persistent server, or fails with a
     * {@link CloudApiException} ({@link CloudApiException.Reason#NOT_FOUND}) if it does not exist
     */
    CompletableFuture<PersistentServer> getPersistentServerById(String id);

    /**
     * Finds a persistent server by its unique identifier.
     *
     * @param id the unique ID of the persistent server
     * @return a CompletableFuture that completes with the persistent server, or an empty Optional if it does not exist
     */
    CompletableFuture<Optional<PersistentServer>> findPersistentServerById(String id);

    /**
     * Retrieves a persistent server by its name. A blank name, or one with a comma or with whitespace or a control
     * character at its start or end, fails the future with {@link CloudApiException.Reason#INVALID_REQUEST}.
     *
     * @param name the name of the persistent server
     * @return a CompletableFuture that completes with the persistent server, or fails with a
     * {@link CloudApiException} ({@link CloudApiException.Reason#NOT_FOUND}) if it does not exist
     */
    CompletableFuture<PersistentServer> getPersistentServerByName(String name);

    /**
     * Finds a persistent server by its name. A blank name, or one with a comma or with whitespace or a control
     * character at its start or end, fails the future with {@link CloudApiException.Reason#INVALID_REQUEST}.
     *
     * @param name the name of the persistent server
     * @return a CompletableFuture that completes with the persistent server, or an empty Optional if it does not exist
     */
    CompletableFuture<Optional<PersistentServer>> findPersistentServerByName(String name);

    /**
     * Retrieves all persistent servers, optionally filtered by a query.
     *
     * @param query optional query parameters to filter results
     * @return a CompletableFuture that completes with a list of matching persistent servers
     */
    CompletableFuture<List<PersistentServer>> getAllPersistentServers(@Nullable PersistentServerQuery query);

    /**
     * Retrieves all persistent servers without any filtering.
     *
     * @return a CompletableFuture that completes with a list of all persistent servers
     */
    default CompletableFuture<List<PersistentServer>> getAllPersistentServers() {
        return getAllPersistentServers(null);
    }

    /**
     * Creates a new persistent server.
     *
     * @param request the configuration for the new persistent server
     * @return a CompletableFuture that completes with the created persistent server
     */
    CompletableFuture<PersistentServer> createPersistentServer(CreatePersistentServerRequest request);

    /**
     * Updates an existing persistent server.
     *
     * @param id      the unique ID of the persistent server to update
     * @param request the updated configuration (only specified fields will be updated)
     * @return a CompletableFuture that completes with the updated persistent server
     */
    CompletableFuture<PersistentServer> updatePersistentServer(String id, UpdatePersistentServerRequest request);

    /**
     * Deletes a persistent server and its referenced blueprint, if present.
     *
     * @param id the unique ID of the persistent server to delete
     * @return a CompletableFuture that completes when the persistent server and its referenced blueprint are deleted
     */
    CompletableFuture<Void> deletePersistentServer(String id);

    /**
     * Updates persistent server properties by merging with existing properties (deep merge).
     *
     * @param id the unique ID of the persistent server
     * @param properties the properties to merge
     * @return a CompletableFuture that completes with the updated properties
     */
    CompletableFuture<Map<String, Object>> updatePersistentServerProperties(String id, Map<String, Object> properties);

    /**
     * Updates a single persistent server property by merging it with existing properties.
     *
     * @param id the unique ID of the persistent server
     * @param key the property key to update
     * @param value the property value to set
     * @return a CompletableFuture that completes with the updated properties
     */
    default CompletableFuture<Map<String, Object>> updatePersistentServerProperty(String id, String key, Object value) {
        return updatePersistentServerProperties(id, Map.of(key, value));
    }

    /**
     * Deletes specific property keys from a persistent server.
     *
     * @param id the unique ID of the persistent server
     * @param keys the property keys to delete
     * @return a CompletableFuture that completes with the remaining properties
     */
    CompletableFuture<Map<String, Object>> deletePersistentServerProperties(String id, List<String> keys);

    /**
     * Deletes a single property key from a persistent server.
     *
     * @param id the unique ID of the persistent server
     * @param key the property key to delete
     * @return a CompletableFuture that completes with the remaining properties
     */
    default CompletableFuture<Map<String, Object>> deletePersistentServerProperty(String id, String key) {
        return deletePersistentServerProperties(id, List.of(key));
    }
}
