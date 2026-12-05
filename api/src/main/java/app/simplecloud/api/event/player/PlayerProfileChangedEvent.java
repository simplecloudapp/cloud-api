package app.simplecloud.api.event.player;

import app.simplecloud.api.player.PlayerProfile;
import java.time.Instant;
import java.util.UUID;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;

/**
 * Event fired when a player's Minecraft profile (name or skin) changes.
 */
public interface PlayerProfileChangedEvent {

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
     * Returns the profile before the change.
     *
     * @return the old profile, or null if the player had none
     */
    @Nullable PlayerProfile getOldProfile();

    /**
     * Returns the profile after the change.
     *
     * @return the new profile, or null if unavailable
     */
    @Nullable PlayerProfile getNewProfile();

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
