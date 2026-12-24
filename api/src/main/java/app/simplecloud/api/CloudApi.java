package app.simplecloud.api;

import app.simplecloud.api.cache.QueryCache;
import app.simplecloud.api.event.EventApi;
import app.simplecloud.api.group.GroupApi;
import app.simplecloud.api.internal.CloudApiImpl;
import app.simplecloud.api.persistentserver.PersistentServerApi;
import app.simplecloud.api.player.PlayerApi;
import app.simplecloud.api.server.ServerApi;

/**
 * Main entry point for the SimpleCloud API.
 *
 * <p>This interface provides access to manage server groups, individual servers,
 * and subscribe to system events. Use the static factory methods to create an instance.
 *
 * <p>Instances whose API classes come from one class loader, and that have the same controller URL, NATS URL,
 * network, secret and failover reconnect delay, share one NATS connection and one HTTP connection pool. So plugins
 * that load the API from the SimpleCloud platform plugin share them, and a plugin that bundles its own copy
 * of the API does not. The shared connections stay open until the last instance that uses them is closed.
 *
 * <p>The maps and tag lists that the API returns are read-only, and so are the maps and lists in them. To change a
 * property, use the methods that update properties.
 *
 * <p>The API runs on daemon threads only, so an open instance does not keep a program running. A program that
 * only waits for events must stay alive itself, for example by waiting in its main method.
 *
 * <p>Example usage:
 * <pre>{@code
 * CloudApi api = CloudApi.create(CloudApiOptions.builder()
 *     .networkId("your-network-id")
 *     .networkSecret("your-secret")
 *     .build());
 *
 * // Manage server groups
 * api.group().getAllGroups().thenAccept(groups -> {
 *     groups.forEach(group -> System.out.println(group.getName()));
 * });
 *
 * // Query servers
 * api.server().getAllServers().thenAccept(servers -> {
 *     System.out.println("Active servers: " + servers.size());
 * });
 *
 * // Subscribe to events
 * Subscription sub = api.event().group().onCreated(event -> {
 *     System.out.println("Group created: " + event.getServerGroupId());
 * });
 * }</pre>
 */
public interface CloudApi extends AutoCloseable {

    /**
     * Creates a CloudAPI instance with default options.
     *
     * <p>Default options are loaded from environment variables:
     * <ul>
     *   <li>SIMPLECLOUD_NETWORK_ID (default: "default")</li>
     *   <li>SIMPLECLOUD_NETWORK_SECRET (default: "")</li>
     *   <li>SIMPLECLOUD_NATS_URL (default: "wss://nats.simplecloud.app:443")</li>
     *   <li>SIMPLECLOUD_NATS_FAILOVER_RECONNECT_AFTER (default: "30s")</li>
     *   <li>SIMPLECLOUD_CONTROLLER_URL (default: "<a href="https://controller.simplecloud.app">...</a>")</li>
     * </ul>
     *
     * @return a new CloudApi instance
     * @throws IllegalArgumentException if the controller URL is invalid
     */
    static CloudApi create() {
        return create(CloudApiOptions.DEFAULT);
    }

    /**
     * Creates a CloudAPI instance with custom options.
     *
     * @param options the configuration options for the API client
     * @return a new CloudApi instance
     * @throws IllegalArgumentException if the controller URL is invalid
     */
    static CloudApi create(CloudApiOptions options) {
        options.requireValidControllerUrl();
        return new CloudApiImpl(options);
    }

    /**
     * Returns the group management API.
     *
     * <p>Use this to create, read, update, and delete server groups.
     *
     * @return the group API
     */
    GroupApi group();

    /**
     * Returns the server management API.
     *
     * <p>Use this to query running servers, start new instances, and stop servers.
     *
     * @return the server API
     */
    ServerApi server();

    /**
     * Returns the persistent server management API.
     *
     * <p>Use this to create, read, update, and delete persistent servers.
     * Persistent servers are long-lived server instances that maintain state across restarts.
     *
     * @return the persistent server API
     */
    PersistentServerApi persistentServer();

    /**
     * Returns the event subscription API.
     *
     * <p>Use this to subscribe to real-time events for groups, servers,
     * persistent servers, and blueprints.
     *
     * @return the event API
     */
    EventApi event();

    /**
     * Returns the player management API.
     *
     * <p>Use this to query online players, send messages, kick, connect, etc.
     * Players implement Adventure's Audience interface for sending content.
     *
     * @return the player API
     */
    PlayerApi player();

    /**
     * Returns the network ID this API is connected to.
     *
     * @return the network ID
     */
    String getNetworkId();

    /**
     * Returns the query cache for manual cache operations.
     *
     * <p>Invalidating entries does not change the network copy, and the statistics do not count reads from it,
     * see {@link app.simplecloud.api.cache.CacheConfig}.
     *
     * <p>Use this for manual invalidation or to inspect cache state:
     * <pre>{@code
     * // Invalidate a specific server
     * cloudApi.cache().invalidate(QueryKey.of("server", serverId));
     *
     * // Invalidate all servers
     * cloudApi.cache().invalidateAll(QueryKey.of("servers"));
     *
     * // Get cache statistics
     * CacheStats stats = cloudApi.cache().getStats();
     * System.out.println("Cache hit rate: " + stats.getHitRate());
     * }</pre>
     *
     * @return the query cache
     */
    QueryCache cache();

    @Override
    default void close() {
    }

}
