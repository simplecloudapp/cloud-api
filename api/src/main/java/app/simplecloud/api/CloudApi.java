package app.simplecloud.api;

import app.simplecloud.api.audience.AudienceApi;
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
 * <p>
 * See <a href="https://simplecloud.app/docs/en/developer/overview">https://simplecloud.app/docs/en/developer/overview</a> for more information.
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
     * @return the group API
     */
    GroupApi group();

    /**
     * Returns the server management API.
     *
     * @return the server API
     */
    ServerApi server();

    /**
     * Returns the persistent server management API.
     *
     * @return the persistent server API
     */
    PersistentServerApi persistentServer();

    /**
     * Returns the blueprint management API.
     *
     * @return the blueprint API
     */
    BlueprintApi blueprint();

    /**
     * Returns the event subscription API.
     *
     * @return the event API
     */
    EventApi event();

    /**
     * Returns the player management API.
     *
     * @return the player API
     */
    PlayerApi player();

    /**
     * Returns the API for sending Adventure content to players, servers, groups and persistent servers.
     *
     * @return the audience API
     */
    AudienceApi audience();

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
