package app.simplecloud.api.event;

import app.simplecloud.api.event.blueprint.BlueprintEventApi;
import app.simplecloud.api.event.group.GroupEventApi;
import app.simplecloud.api.event.persistentserver.PersistentServerEventApi;
import app.simplecloud.api.event.player.PlayerEventApi;
import app.simplecloud.api.event.server.ServerEventApi;

/**
 * API for subscribing to real-time system events.
 *
 * <p>Provides access to event streams for various system entities.
 * All event subscriptions return a {@link Subscription} that must be
 * closed when no longer needed to prevent resource leaks.
 *
 * <p>While the controller lets this client keep a local copy of the network, a server, group or persistent server
 * event normally reaches its handler once the copy holds the change, at most 3 seconds after it arrived. So a read in
 * the handler sees the change. Rarely, for example when the controller's database is slow, the controller cannot
 * tell which change an event belongs to. Such an event comes at once, and a read in its handler may not see the
 * change yet.
 */
public interface EventApi {

    /**
     * Returns the event API for server group events.
     *
     * @return the group event API
     */
    GroupEventApi group();

    /**
     * Returns the event API for server instance events.
     *
     * @return the server event API
     */
    ServerEventApi server();

    /**
     * Returns the event API for persistent server events.
     *
     * @return the persistent server event API
     */
    PersistentServerEventApi persistentServer();

    /**
     * Returns the event API for blueprint events.
     *
     * @return the blueprint event API
     */
    BlueprintEventApi blueprint();

    /**
     * Returns the event API for player events.
     *
     * @return the player event API
     */
    PlayerEventApi player();

}

