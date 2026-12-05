package app.simplecloud.api.event.player;

import app.simplecloud.api.player.CloudPlayer;
import java.time.Instant;
import java.util.UUID;
import net.kyori.adventure.text.Component;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;

/**
 * Event fired when a player is kicked from the network.
 */
public interface PlayerKickEvent {

    /**
     * Returns the network ID this event belongs to.
     *
     * @return the network ID
     */
    String getNetworkId();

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

    /**
     * @deprecated use {@link #timestamp()}; will be removed in 1.0.0
     */
    @Deprecated(forRemoval = true)
    @ApiStatus.ScheduledForRemoval(inVersion = "1.0.0")
    String getTimestamp();

    /**
     * Returns the time when this event occurred.
     *
     * @return the time
     */
    default Instant timestamp() {
        return Instant.parse(getTimestamp());
    }
}
