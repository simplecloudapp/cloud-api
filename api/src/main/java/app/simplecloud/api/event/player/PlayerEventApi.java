package app.simplecloud.api.event.player;

import app.simplecloud.api.event.Subscription;

import java.util.function.Consumer;

/**
 * API for subscribing to player events.
 */
public interface PlayerEventApi {

    /**
     * Subscribes to player login events.
     *
     * @param handler the callback to invoke when a player logs in
     * @return a subscription that can be closed to stop receiving events
     */
    Subscription onLogin(Consumer<? super PlayerLoginEvent> handler);

    /**
     * Subscribes to player disconnect events.
     *
     * @param handler the callback to invoke when a player disconnects
     * @return a subscription that can be closed to stop receiving events
     */
    Subscription onDisconnect(Consumer<? super PlayerDisconnectEvent> handler);

    /**
     * Subscribes to player server switch events.
     *
     * @param handler the callback to invoke when a player switches servers
     * @return a subscription that can be closed to stop receiving events
     */
    Subscription onServerSwitch(Consumer<? super PlayerServerSwitchEvent> handler);

    /**
     * Subscribes to player kick events.
     *
     * @param handler the callback to invoke when a player is kicked
     * @return a subscription that can be closed to stop receiving events
     */
    Subscription onKick(Consumer<? super PlayerKickEvent> handler);

    /**
     * Subscribes to player profile change events (name or skin changes).
     *
     * @param handler the callback to invoke when a player's profile changes
     * @return a subscription that can be closed to stop receiving events
     */
    Subscription onProfileChanged(Consumer<? super PlayerProfileChangedEvent> handler);

    /**
     * Subscribes to player client settings update events.
     *
     * @param handler the callback to invoke when a player's client settings change
     * @return a subscription that can be closed to stop receiving events
     */
    Subscription onClientSettingsUpdated(Consumer<? super PlayerClientSettingsUpdatedEvent> handler);

    /**
     * Subscribes to player properties update events.
     *
     * @param handler the callback to invoke when a player's properties change
     * @return a subscription that can be closed to stop receiving events
     */
    Subscription onPropertiesUpdated(Consumer<? super PlayerPropertiesUpdatedEvent> handler);
}
