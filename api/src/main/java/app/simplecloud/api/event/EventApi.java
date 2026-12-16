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
 * <p>For server, group and persistent server events, the API can wait up to 3 seconds before calling the
 * handler so an answering network copy can catch up to the event's revision. If the wait expires, reads use
 * HTTP and can return a result cached before the event. An event without a revision is delivered without
 * waiting, so the change may not yet be visible in the copy either.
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

