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
 * <p>The controller can let a local copy of the network answer persistent server lookups and list queries.
 * <ul>
 *   <li>Reads from the copy complete on the caller's thread. If the copy lacks an item, the lookup reports
 *       it as missing without asking the controller. An ID received from another server may appear later.</li>
 *   <li>Player counts normally refresh every 5 seconds. A missed update can leave older values in the copy.</li>
 *   <li>After a successful persistent server write, the API can wait up to 3 seconds for the copy to catch up
 *       before completing the future. If the wait expires, the copy stops answering until it catches up.</li>
 *   <li>Waiting for that future in an event handler delays later events on the same thread.</li>
 * </ul>
 * A read that starts just as the copy stops answering can fail with {@link CloudApiException.Reason#UNAVAILABLE}.
 * Later reads use HTTP and its usual caches until the copy can answer again.
 * A cached HTTP result can be older than a previous local read or a recent write.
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
     * Retrieves a persistent server by its name.
     * A blank name, a comma or NUL (U+0000) anywhere, or whitespace or a control character at either end
     * fails the future with {@link CloudApiException.Reason#INVALID_REQUEST}.
     *
     * @param name the name of the persistent server
     * @return a CompletableFuture that completes with the persistent server, or fails with a
     * {@link CloudApiException} ({@link CloudApiException.Reason#NOT_FOUND}) if it does not exist
     */
    CompletableFuture<PersistentServer> getPersistentServerByName(String name);

    /**
     * Finds a persistent server by its name.
     * A blank name, a comma or NUL (U+0000) anywhere, or whitespace or a control character at either end
     * fails the future with {@link CloudApiException.Reason#INVALID_REQUEST}.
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
