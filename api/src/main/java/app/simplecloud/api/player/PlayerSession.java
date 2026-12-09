package app.simplecloud.api.player;

import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;

import java.time.Instant;
import java.util.UUID;

/**
 * One stay of a player on the network, from login to logout.
 *
 * @param id the session ID
 * @param networkId the ID of the network
 * @param playerId the player's UUID
 * @param addressHash a SHA-256 hash of the player's IP address, so sessions from the same address can be matched
 *     without storing the address, or null if unknown
 * @param clientVersion the protocol version of the player's client, such as {@code 765} for 1.20.4
 * @param onlineMode whether the proxy ran in online mode, so the UUID is a Mojang UUID
 * @param loginTime when the player logged in
 * @param logoutTime when the player logged out, or null while the session is active
 * @param durationSeconds how long the session lasted in seconds, or null while it is active
 * @param clientSettings the client settings the proxy reported, or null if it reported none
 */
public record PlayerSession(
        String id,
        String networkId,
        UUID playerId,
        @Nullable String addressHash,
        int clientVersion,
        boolean onlineMode,
        Instant loginTime,
        @Nullable Instant logoutTime,
        @Nullable Long durationSeconds,
        @Nullable PlayerClientSettings clientSettings) {

    /**
     * Returns whether the player is still online in this session.
     *
     * @return true if the session has no logout time yet
     */
    public boolean isActive() {
        return logoutTime == null;
    }

    /**
     * @deprecated use {@link #id()}; will be removed in 1.0.0
     */
    @Deprecated(forRemoval = true)
    @ApiStatus.ScheduledForRemoval(inVersion = "1.0.0")
    public String getId() {
        return id;
    }

    /**
     * @deprecated use {@link #networkId()}; will be removed in 1.0.0
     */
    @Deprecated(forRemoval = true)
    @ApiStatus.ScheduledForRemoval(inVersion = "1.0.0")
    public String getNetworkId() {
        return networkId;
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
     * @deprecated use {@link #addressHash()}; will be removed in 1.0.0
     */
    @Deprecated(forRemoval = true)
    @ApiStatus.ScheduledForRemoval(inVersion = "1.0.0")
    public @Nullable String getAddressHash() {
        return addressHash;
    }

    /**
     * @deprecated use {@link #clientVersion()}; will be removed in 1.0.0
     */
    @Deprecated(forRemoval = true)
    @ApiStatus.ScheduledForRemoval(inVersion = "1.0.0")
    public int getClientVersion() {
        return clientVersion;
    }

    /**
     * @deprecated use {@link #onlineMode()}; will be removed in 1.0.0
     */
    @Deprecated(forRemoval = true)
    @ApiStatus.ScheduledForRemoval(inVersion = "1.0.0")
    public boolean isOnlineMode() {
        return onlineMode;
    }

    /**
     * @deprecated use {@link #loginTime()}; will be removed in 1.0.0
     */
    @Deprecated(forRemoval = true)
    @ApiStatus.ScheduledForRemoval(inVersion = "1.0.0")
    public String getLoginTime() {
        return loginTime.toString();
    }

    /**
     * @deprecated use {@link #logoutTime()}; will be removed in 1.0.0
     */
    @Deprecated(forRemoval = true)
    @ApiStatus.ScheduledForRemoval(inVersion = "1.0.0")
    public @Nullable String getLogoutTime() {
        return logoutTime == null ? null : logoutTime.toString();
    }

    /**
     * @deprecated use {@link #durationSeconds()}; will be removed in 1.0.0
     */
    @Deprecated(forRemoval = true)
    @ApiStatus.ScheduledForRemoval(inVersion = "1.0.0")
    public @Nullable Long getDurationSeconds() {
        return durationSeconds;
    }

    /**
     * @deprecated use {@link #clientSettings()}; will be removed in 1.0.0
     */
    @Deprecated(forRemoval = true)
    @ApiStatus.ScheduledForRemoval(inVersion = "1.0.0")
    public @Nullable PlayerClientSettings getClientSettings() {
        return clientSettings;
    }
}
