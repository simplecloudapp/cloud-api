package app.simplecloud.api.player;

import net.kyori.adventure.audience.Audience;
import net.kyori.adventure.text.Component;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/**
 * A player that is online in the network.
 *
 */
public interface CloudPlayer extends Audience {

    /**
     * Returns the player's unique ID.
     *
     * @return the player's UUID
     */
    UUID getUniqueId();

    /**
     * Returns the player's username.
     *
     * @return the player's name
     */
    String getName();

    /**
     * Returns the player's display name.
     *
     * @return the display name, or {@code null} if none is set
     */
    @Nullable String getDisplayName();

    /**
     * Returns the name of the proxy the player is connected through.
     *
     * @return the proxy name, or null if unavailable
     */
    @Nullable String getConnectedProxyName();

    /**
     * Returns the name of the server the player is currently on.
     *
     * @return the server name, or null if not connected to a backend server
     */
    @Nullable String getConnectedServerName();

    /**
     * Returns whether the player is currently online.
     *
     * @return true if online
     */
    boolean isOnline();

    /**
     * Returns accumulated online time in seconds.
     *
     * @return total online time in seconds
     */
    long getOnlineTimeSeconds();

    /**
     * Returns the active session ID when online.
     *
     * @return session ID, or null if unavailable
     */
    @Nullable String getSessionId();

    /**
     * @deprecated use {@link #firstSeen()}; will be removed in 1.0.0
     */
    @Deprecated(forRemoval = true)
    @ApiStatus.ScheduledForRemoval(inVersion = "1.0.0")
    @Nullable String getFirstSeen();

    /**
     * Returns the first seen time.
     *
     * @return the time, or null if unavailable
     */
    default @Nullable Instant firstSeen() {
        String value = getFirstSeen();
        return value == null ? null : Instant.parse(value);
    }

    /**
     * @deprecated use {@link #lastSeen()}; will be removed in 1.0.0
     */
    @Deprecated(forRemoval = true)
    @ApiStatus.ScheduledForRemoval(inVersion = "1.0.0")
    @Nullable String getLastSeen();

    /**
     * Returns the last seen time.
     *
     * @return the time, or null if unavailable
     */
    default @Nullable Instant lastSeen() {
        String value = getLastSeen();
        return value == null ? null : Instant.parse(value);
    }

    /**
     * Returns custom player properties.
     *
     * @return immutable map of properties (empty if none)
     */
    Map<String, String> getProperties();

    /**
     * Kicks the player from the network with the specified reason.
     *
     * @param reason the kick reason displayed to the player
     * @return a future containing true if the proxy kicked the player, false if the player is not online or the
     *         kick failed
     */
    CompletableFuture<Boolean> kick(Component reason);

    /**
     * Connects the player to a server.
     *
     * <p>See {@link PlayerApi#connectTo(UUID, ConnectTarget)} for how each target is resolved and when the
     * future fails.
     *
     * @param target where to send the player
     * @return a future containing the outcome
     * @throws NullPointerException if the target is null
     * @throws IllegalArgumentException if the target doesn't come from a {@link ConnectTarget} factory method
     */
    CompletableFuture<ConnectOutcome> connectTo(ConnectTarget target);

    /**
     * Connects the player to a server by the name the proxy registered it under, without the controller.
     *
     * @param serverName the name of the server on the proxy
     * @return a future containing the connection result; a connect that fails, can't be sent or gets no
     * answer gives {@link ConnectResult#CONNECTION_FAILED}
     * @throws NullPointerException if the server name is null
     * @deprecated Use {@link #connectTo(ConnectTarget)} with {@link ConnectTarget#registeredServerName(String)},
     * whose {@link ConnectOutcome} says why a connect failed.
     */
    @Deprecated(forRemoval = true)
    @ApiStatus.ScheduledForRemoval(inVersion = "1.0.0")
    CompletableFuture<ConnectResult> connectDirect(String serverName);

    /**
     * Connects the player to a server by the name the proxy registered it under, exactly like
     * {@link #connectDirect(String)}.
     *
     * @param serverName the name of the server on the proxy
     * @return a future containing the connection result
     * @throws NullPointerException if the server name is null
     * @deprecated The name doesn't say which name it takes. Use {@link #connectTo(ConnectTarget)} with
     * {@link ConnectTarget#registeredServerName(String)} for the proxy's name, or with
     * {@link ConnectTarget#serverName(String)} for the cloud name.
     */
    @Deprecated(forRemoval = true)
    @ApiStatus.ScheduledForRemoval(inVersion = "1.0.0")
    CompletableFuture<ConnectResult> connect(String serverName);

    /**
     * Connects the player to a server of the group with the given name, through the controller.
     *
     * @param groupName the name of the target server group, matched case-insensitively
     * @param selectionMode how the target server is chosen, or null for {@link ServerSelectionMode#RANDOM}
     * @return a future containing the connection result
     * @throws NullPointerException if the group name is null
     * @deprecated The name doesn't say whether it takes a group name or ID. Use {@link #connectTo(ConnectTarget)}
     * with {@link ConnectTarget#groupName(String, ServerSelectionMode)}.
     */
    @Deprecated(forRemoval = true)
    @ApiStatus.ScheduledForRemoval(inVersion = "1.0.0")
    CompletableFuture<ConnectResult> connectToGroup(String groupName, @Nullable ServerSelectionMode selectionMode);

    /**
     * Connects the player to a random server of the group with the given name, through the controller.
     *
     * @param groupName the name of the target server group, matched case-insensitively
     * @return a future containing the connection result
     * @throws NullPointerException if the group name is null
     * @deprecated The name doesn't say whether it takes a group name or ID. Use {@link #connectTo(ConnectTarget)}
     * with {@link ConnectTarget#groupName(String)}.
     */
    @Deprecated(forRemoval = true)
    @ApiStatus.ScheduledForRemoval(inVersion = "1.0.0")
    default CompletableFuture<ConnectResult> connectToGroup(String groupName) {
        return connectToGroup(groupName, ServerSelectionMode.RANDOM);
    }

    /**
     * Connects the player to the running server of a persistent server, through the controller.
     *
     * @param persistentServerId the UUID of the target persistent server
     * @return a future containing the connection result
     * @throws NullPointerException if the persistent server ID is null
     * @deprecated The name doesn't say that it takes an ID. Use {@link #connectTo(ConnectTarget)} with
     * {@link ConnectTarget#persistentServerId(String)}.
     */
    @Deprecated(forRemoval = true)
    @ApiStatus.ScheduledForRemoval(inVersion = "1.0.0")
    CompletableFuture<ConnectResult> connectToPersistentServer(String persistentServerId);

    /**
     * Result of a connect from the deprecated connect methods. {@link #connectTo(ConnectTarget)} returns a
     * {@link ConnectOutcome} with a {@link ConnectStatus} instead. This enum gets no new values.
     */
    enum ConnectResult {
        /**
         * The player was successfully connected to the server.
         */
        SUCCESS,

        /**
         * The target server was not found. The deprecated methods also return it when the target has no
         * available server, or when the player's proxy doesn't know the server.
         */
        SERVER_NOT_FOUND,

        /**
         * The player is already connected to the target server.
         */
        ALREADY_CONNECTED,

        /**
         * The player was not found (may have disconnected).
         */
        PLAYER_NOT_FOUND,

        /**
         * The connection failed for an unknown reason.
         */
        CONNECTION_FAILED
    }
}
