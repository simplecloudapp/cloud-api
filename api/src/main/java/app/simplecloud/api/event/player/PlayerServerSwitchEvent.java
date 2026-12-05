package app.simplecloud.api.event.player;

import app.simplecloud.api.player.CloudPlayer;
import java.time.Instant;
import java.util.UUID;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;

/**
 * Event fired when a player switches to another server.
 */
public interface PlayerServerSwitchEvent {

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
     * Returns the name of the server the player left.
     *
     * @return the previous server name, or null if the player had no previous server
     */
    @Nullable String getPreviousServerName();

    /**
     * Returns the name of the server the player joined.
     *
     * @return the new server name
     */
    String getNewServerName();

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
