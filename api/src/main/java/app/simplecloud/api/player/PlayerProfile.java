package app.simplecloud.api.player;

import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;

import java.time.Instant;
import java.util.UUID;

/**
 * A name and skin a player had on this network. The controller records a new profile each time the name or
 * skin changes on login.
 *
 * @param id the ID of this profile entry
 * @param playerId the player's UUID
 * @param name the player's name at that time
 * @param texture the Base64 skin texture value, or null if the player had none
 * @param createdAt when the profile was recorded, or null if unknown
 */
public record PlayerProfile(
        String id,
        UUID playerId,
        String name,
        @Nullable String texture,
        @Nullable Instant createdAt) {

    /**
     * @deprecated use {@link #id()}; will be removed in 1.0.0
     */
    @Deprecated(forRemoval = true)
    @ApiStatus.ScheduledForRemoval(inVersion = "1.0.0")
    public String getId() {
        return id;
    }

    /**
     * @deprecated use {@link #playerId()}; will be removed in 1.0.0
     */
    @Deprecated(forRemoval = true)
    @ApiStatus.ScheduledForRemoval(inVersion = "1.0.0")
    public UUID getPlayerId() {
        return playerId;
    }

    /**
     * @deprecated use {@link #name()}; will be removed in 1.0.0
     */
    @Deprecated(forRemoval = true)
    @ApiStatus.ScheduledForRemoval(inVersion = "1.0.0")
    public String getName() {
        return name;
    }

    /**
     * @deprecated use {@link #texture()}; will be removed in 1.0.0
     */
    @Deprecated(forRemoval = true)
    @ApiStatus.ScheduledForRemoval(inVersion = "1.0.0")
    public @Nullable String getTexture() {
        return texture;
    }

    /**
     * @deprecated use {@link #createdAt()}; will be removed in 1.0.0
     */
    @Deprecated(forRemoval = true)
    @ApiStatus.ScheduledForRemoval(inVersion = "1.0.0")
    public @Nullable String getCreatedAt() {
        return createdAt == null ? null : createdAt.toString();
    }
}
