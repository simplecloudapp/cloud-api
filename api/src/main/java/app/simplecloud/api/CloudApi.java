package app.simplecloud.api;

import app.simplecloud.api.blueprint.BlueprintApi;
import app.simplecloud.api.cache.QueryCache;
import app.simplecloud.api.event.EventApi;
import app.simplecloud.api.group.GroupApi;
import app.simplecloud.api.internal.CloudApiImpl;
import app.simplecloud.api.persistentserver.PersistentServerApi;
import app.simplecloud.api.player.PlayerApi;
import app.simplecloud.api.server.ServerApi;
import app.simplecloud.api.stats.StatsApi;

/**
 * Main entry point for the SimpleCloud API.
 *
 * See https://simplecloud.app/docs/en/developer/overview
 */
public interface CloudApi extends AutoCloseable {

    /**
     * Creates an API with the options from the environment variables.
     *
     * @return a new API
     */
    static CloudApi create() {
        return create(CloudApiOptions.DEFAULT);
    }

    /**
     * Creates an API with the given options.
     *
     * @param options the options
     * @return a new API
     */
    static CloudApi create(CloudApiOptions options) {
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
     *
     * @return the persistent server API
     */
    PersistentServerApi persistentServer();

    /**
     * Returns the blueprint management API.
     *
     * <p>Use this to create, read, update, and delete blueprints.
     *
     * @return the blueprint API
     */
    BlueprintApi blueprint();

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
     * <p>Use this to find online players, send them messages, kick them or connect them to other servers.
     *
     * @return the player API
     */
    PlayerApi player();

    /**
     * Returns the network statistics API.
     *
     * @return the stats API
     */
    StatsApi stats();

    /**
     * Returns the network ID this API is connected to.
     *
     * @return the network ID
     */
    String getNetworkId();

    /**
     * Returns the cache in front of the controller's REST API.
     *
     * @return the query cache
     */
    QueryCache cache();

    /**
     * Closes the NATS connection and stops the cache. The API can't be used afterwards.
     */
    @Override
    default void close() {}
}
