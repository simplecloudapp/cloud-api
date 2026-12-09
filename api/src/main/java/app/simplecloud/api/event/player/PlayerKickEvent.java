package app.simplecloud.api.event.player;

import app.simplecloud.api.event.CloudEvent;
import app.simplecloud.api.player.CloudPlayer;
import net.kyori.adventure.text.Component;
import org.jetbrains.annotations.Nullable;

import java.util.UUID;

/**
 * Event fired when a player is kicked through the controller, for example with
 * {@link app.simplecloud.api.player.PlayerApi#kick(UUID, Component)}. Kicks done directly on a proxy or by a plugin
 * fire no such event. It can arrive after the player's disconnect event.
 */
public interface PlayerKickEvent extends CloudEvent {

    /**
     * Returns the UUID of the player this event is about.
     *
     * @return the player's UUID
     */
    UUID getPlayerId();

    /**
     * Returns the name of the server the player was on when kicked.
     *
     * @return the server name, or null if unavailable
     */
    @Nullable String getServerName();

    /**
     * Returns the kick reason.
     *
     * @return the reason, or null if none was given
     */
    @Nullable Component getReason();

    /**
     * Returns the player as reported by the controller with this event.
     *
     * @return the player, or null if the controller sent no player data
     */
    @Nullable CloudPlayer getPlayer();
}
