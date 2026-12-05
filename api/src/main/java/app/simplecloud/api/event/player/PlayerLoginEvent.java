package app.simplecloud.api.event.player;

import app.simplecloud.api.player.CloudPlayer;
import java.time.Instant;
import java.util.UUID;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;

/**
 * Event fired when a player logs into the network.
 */
public interface PlayerLoginEvent {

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
     * Returns the name of the proxy the player logged in through.
     *
     * @return the proxy name, or null if unavailable
     */
    @Nullable String getProxyName();

    /**
     * Returns the ID of the session started by this login.
     *
     * @return the session ID, or null if unavailable
     */
    @Nullable String getSessionId();

    /**
     * Returns whether this is the player's first login on this network.
     *
     * @return true for a new player
     */
    boolean isNewPlayer();

    /**
     * Returns whether the player's name changed since their last login.
     *
     * @return true if the name changed
     */
    boolean isNameChanged();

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
