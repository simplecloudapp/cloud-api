package app.simplecloud.api.event.player;

import app.simplecloud.api.player.CloudPlayer;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;

/**
 * Event fired when a player's properties are replaced, merged or deleted.
 */
public interface PlayerPropertiesUpdatedEvent {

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
     * Returns the player's properties before the change.
     *
     * @return immutable map of the previous properties (empty if none)
     */
    Map<String, String> getOldProperties();

    /**
     * Returns the player's properties after the change.
     *
     * @return immutable map of the current properties (empty if none)
     */
    Map<String, String> getProperties();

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
