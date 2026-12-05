package app.simplecloud.api.event.player;

import app.simplecloud.api.player.PlayerClientSettings;
import java.time.Instant;
import java.util.UUID;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;

/**
 * Event fired when a player's client settings are updated.
 */
public interface PlayerClientSettingsUpdatedEvent {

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
     * Returns the ID of the session the settings belong to.
     *
     * @return the session ID, or null if unavailable
     */
    @Nullable String getSessionId();

    /**
     * Returns the updated client settings.
     *
     * @return the settings, or null if unavailable
     */
    @Nullable PlayerClientSettings getSettings();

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
