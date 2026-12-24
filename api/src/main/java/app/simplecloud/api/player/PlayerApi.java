package app.simplecloud.api.player;

import net.kyori.adventure.text.Component;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.LongUnaryOperator;

/**
 * API for querying and managing players connected to the cloud network.
 *
 * <p>cloud-api implements this interface. Plugins use it but don't implement it, so later releases may add
 * methods to it.
 *
 * <p>Example usage:
 * <pre>{@code
 * PlayerApi players = api.player();
 *
 * // Get a specific player by UUID
 * players.find(uuid).thenAccept(player -> player.ifPresent(
 *         p -> p.sendMessage(Component.text("Hello!"))
 * ));
 *
 * // Get all online players
 * players.getOnlinePlayers().thenAccept(allPlayers -> {
 *     System.out.println("Online players: " + allPlayers.size());
 * });
 *
 * // Get players on a specific server
 * players.getOnlinePlayers("lobby-1").thenAccept(lobbyPlayers -> {
 *     lobbyPlayers.forEach(p -> p.sendMessage(Component.text("Welcome to lobby!")));
 * });
 *
 * // Top 10 players by online time
 * players.list(PlayerQuery.create()
 *         .sortBy(PlayerQuery.SortField.ONLINE_TIME)
 *         .sortOrder(PlayerQuery.SortOrder.DESC)
 *         .limit(10))
 *     .thenAccept(top -> top.forEach(p -> System.out.println(p.getName())));
 * }</pre>
 */
public interface PlayerApi {

    /**
     * Gets a player by their unique ID.
     *
     * @param uniqueId the player's UUID
     * @return a future containing the player, completed with a {@link app.simplecloud.api.CloudApiException}
     *         with reason {@code NOT_FOUND} if the player does not exist
     */
    CompletableFuture<CloudPlayer> get(UUID uniqueId);

    /**
     * Gets a player by their username.
     *
     * @param name the player's username (case-insensitive)
     * @return a future containing the player, completed with a {@link app.simplecloud.api.CloudApiException}
     *         with reason {@code NOT_FOUND} if the player does not exist
     */
    CompletableFuture<CloudPlayer> get(String name);

    /**
     * Finds a player by their unique ID.
     *
     * @param uniqueId the player's UUID
     * @return a future containing the player, or an empty Optional if not found
     */
    CompletableFuture<Optional<CloudPlayer>> find(UUID uniqueId);

    /**
     * Finds a player by their username.
     *
     * @param name the player's username (case-insensitive)
     * @return a future containing the player, or an empty Optional if not found
     */
    CompletableFuture<Optional<CloudPlayer>> find(String name);

    /**
     * Gets all players currently online on the network.
     *
     * @return a future containing a list of all online players
     */
    CompletableFuture<List<CloudPlayer>> getOnlinePlayers();

    /**
     * Gets all players currently connected to the given server.
     *
     * @param serverName the server name, or null for all online players
     * @return a future containing a list of online players on that server
     */
    CompletableFuture<List<CloudPlayer>> getOnlinePlayers(@Nullable String serverName);

    /**
     * Lists known players (online and offline) with filtering, sorting and pagination.
     *
     * <p>Without an explicit {@link PlayerQuery#limit(int)} the controller returns at most 50 players.
     *
     * @param query the query, or null for the controller defaults
     * @return a future containing the matching players
     */
    CompletableFuture<List<CloudPlayer>> list(@Nullable PlayerQuery query);

    /**
     * Gets the total number of players online on the network.
     *
     * @return a future containing the online player count
     */
    CompletableFuture<Integer> getOnlinePlayerCount();

    /**
     * Gets the accumulated online time for a player in seconds.
     *
     * @param uniqueId the player's UUID
     * @return a future containing the accumulated online time in seconds
     */
    CompletableFuture<Long> getOnlineTimeSeconds(UUID uniqueId);

    /**
     * Sets the accumulated online time for a player.
     *
     * @param uniqueId the player's UUID
     * @param seconds the new accumulated online time in seconds
     * @return a future containing the updated player
     */
    CompletableFuture<CloudPlayer> setOnlineTimeSeconds(UUID uniqueId, long seconds);

    /**
     * Resets the accumulated online time for a player.
     *
     * @param uniqueId the player's UUID
     * @return a future containing the updated player
     */
    default CompletableFuture<CloudPlayer> resetOnlineTime(UUID uniqueId) {
        return setOnlineTimeSeconds(uniqueId, 0L);
    }

    /**
     * Updates the accumulated online time by reading the current value, applying
     * the updater, and writing the resulting value.
     *
     * <p>This is a client-side read-modify-write helper. Callers that need
     * strict atomicity should prefer a controller-side delta endpoint when one
     * is available.
     *
     * @param uniqueId the player's UUID
     * @param updater function receiving the current online time in seconds
     * @return a future containing the updated player
     */
    default CompletableFuture<CloudPlayer> updateOnlineTimeSeconds(UUID uniqueId, LongUnaryOperator updater) {
        if (updater == null) {
            return CompletableFuture.failedFuture(new IllegalArgumentException("updater must not be null"));
        }
        return getOnlineTimeSeconds(uniqueId).thenCompose(current -> setOnlineTimeSeconds(uniqueId, updater.applyAsLong(current)));
    }

    /**
     * Adds seconds to the accumulated online time for a player.
     *
     * @param uniqueId the player's UUID
     * @param seconds the seconds to add
     * @return a future containing the updated player
     */
    default CompletableFuture<CloudPlayer> addOnlineTimeSeconds(UUID uniqueId, long seconds) {
        if (seconds < 0) {
            return CompletableFuture.failedFuture(new IllegalArgumentException("seconds must be >= 0"));
        }
        return updateOnlineTimeSeconds(uniqueId, current -> Math.addExact(current, seconds));
    }

    /**
     * Removes seconds from the accumulated online time for a player.
     *
     * <p>The resulting online time is clamped to zero.
     *
     * @param uniqueId the player's UUID
     * @param seconds the seconds to remove
     * @return a future containing the updated player
     */
    default CompletableFuture<CloudPlayer> removeOnlineTimeSeconds(UUID uniqueId, long seconds) {
        if (seconds < 0) {
            return CompletableFuture.failedFuture(new IllegalArgumentException("seconds must be >= 0"));
        }
        return updateOnlineTimeSeconds(uniqueId, current -> current <= seconds ? 0L : current - seconds);
    }

    /**
     * Resets the first seen timestamp of a player to now.
     *
     * @param uniqueId the player's UUID
     * @return a future containing the updated player
     */
    CompletableFuture<CloudPlayer> resetFirstSeen(UUID uniqueId);

    /**
     * Resets the last seen timestamp of a player to now.
     *
     * @param uniqueId the player's UUID
     * @return a future containing the updated player
     */
    CompletableFuture<CloudPlayer> resetLastSeen(UUID uniqueId);

    /**
     * Gets all custom properties of a player.
     *
     * @param uniqueId the player's UUID
     * @return a future containing a read-only map of the properties (empty if none)
     */
    CompletableFuture<Map<String, String>> getPlayerProperties(UUID uniqueId);

    /**
     * Replaces all custom properties of a player.
     *
     * <p>Keys not contained in {@code properties} are removed. Use
     * {@link #updatePlayerProperties(UUID, Map)} to merge instead.
     *
     * <p>The map is copied when you call this method, so you can change it afterwards.
     *
     * @param uniqueId the player's UUID
     * @param properties the new properties
     * @return a future containing a read-only map of the stored properties
     */
    CompletableFuture<Map<String, String>> setPlayerProperties(UUID uniqueId, Map<String, String> properties);

    /**
     * Updates player properties by merging with existing properties.
     *
     * <p>The map is copied when you call this method, so you can change it afterwards.
     *
     * @param uniqueId the player's UUID
     * @param properties the properties to merge
     * @return a future containing a read-only map of the updated properties
     */
    CompletableFuture<Map<String, String>> updatePlayerProperties(UUID uniqueId, Map<String, String> properties);

    /**
     * Updates a single player property by merging it with existing properties.
     *
     * @param uniqueId the player's UUID
     * @param key the property key to update
     * @param value the property value to set
     * @return a future containing a read-only map of the updated properties
     */
    default CompletableFuture<Map<String, String>> updatePlayerProperty(UUID uniqueId, String key, String value) {
        return updatePlayerProperties(uniqueId, Map.of(key, value));
    }

    /**
     * Deletes specific property keys from a player.
     *
     * <p>The list is copied when you call this method, so you can change it afterwards.
     *
     * @param uniqueId the player's UUID
     * @param keys the property keys to delete
     * @return a future containing a read-only map of the remaining properties
     */
    CompletableFuture<Map<String, String>> deletePlayerProperties(UUID uniqueId, List<String> keys);

    /**
     * Deletes a single property key from a player.
     *
     * @param uniqueId the player's UUID
     * @param key the property key to delete
     * @return a future containing a read-only map of the remaining properties
     */
    default CompletableFuture<Map<String, String>> deletePlayerProperty(UUID uniqueId, String key) {
        return deletePlayerProperties(uniqueId, List.of(key));
    }

    /**
     * Lists the recorded profiles (name and skin history) of a player, newest first.
     *
     * @param uniqueId the player's UUID
     * @param limit the page size, between 1 and 100
     * @param offset the number of profiles to skip
     * @return a future containing the requested profiles
     */
    CompletableFuture<List<PlayerProfile>> getProfiles(UUID uniqueId, int limit, int offset);

    /**
     * Lists the first 50 recorded profiles of a player, newest first.
     *
     * @param uniqueId the player's UUID
     * @return a future containing the profiles
     */
    default CompletableFuture<List<PlayerProfile>> getProfiles(UUID uniqueId) {
        return getProfiles(uniqueId, 50, 0);
    }

    /**
     * Gets the most recent profile of a player.
     *
     * @param uniqueId the player's UUID
     * @return a future containing the profile, completed with a {@link app.simplecloud.api.CloudApiException}
     *         with reason {@code NOT_FOUND} if none was recorded
     */
    CompletableFuture<PlayerProfile> getLatestProfile(UUID uniqueId);

    /**
     * Finds the most recent profile of a player.
     *
     * @param uniqueId the player's UUID
     * @return a future containing the profile, or an empty Optional if none was recorded
     */
    CompletableFuture<Optional<PlayerProfile>> findLatestProfile(UUID uniqueId);

    /**
     * Lists the sessions of a player, newest first.
     *
     * @param uniqueId the player's UUID
     * @param limit the page size, between 1 and 100
     * @param offset the number of sessions to skip
     * @return a future containing the requested sessions
     */
    CompletableFuture<List<PlayerSession>> getSessions(UUID uniqueId, int limit, int offset);

    /**
     * Lists the first 50 sessions of a player, newest first.
     *
     * @param uniqueId the player's UUID
     * @return a future containing the sessions
     */
    default CompletableFuture<List<PlayerSession>> getSessions(UUID uniqueId) {
        return getSessions(uniqueId, 50, 0);
    }

    /**
     * Gets the active session of a player including its client settings.
     *
     * @param uniqueId the player's UUID
     * @return a future containing the session, completed with a {@link app.simplecloud.api.CloudApiException}
     *         with reason {@code NOT_FOUND} if the player is offline
     */
    CompletableFuture<PlayerSession> getCurrentSession(UUID uniqueId);

    /**
     * Finds the active session of a player including its client settings.
     *
     * @param uniqueId the player's UUID
     * @return a future containing the session, or an empty Optional if the player is offline
     */
    CompletableFuture<Optional<PlayerSession>> findCurrentSession(UUID uniqueId);

    /**
     * Gets the client settings of a player's active session.
     *
     * @param uniqueId the player's UUID
     * @return a future containing the settings, completed with a {@link app.simplecloud.api.CloudApiException}
     *         with reason {@code NOT_FOUND} if unavailable
     */
    CompletableFuture<PlayerClientSettings> getClientSettings(UUID uniqueId);

    /**
     * Finds the client settings of a player's active session.
     *
     * @param uniqueId the player's UUID
     * @return a future containing the settings, or an empty Optional if unavailable
     */
    CompletableFuture<Optional<PlayerClientSettings>> findClientSettings(UUID uniqueId);

    /**
     * Updates the stored client settings of a player's active session.
     *
     * <p>This only changes what the cloud stores; it does not change the settings of the client itself.
     *
     * @param uniqueId the player's UUID
     * @param request the fields to change
     * @return a future containing the updated settings
     */
    CompletableFuture<PlayerClientSettings> updateClientSettings(UUID uniqueId, UpdateClientSettingsRequest request);

    /**
     * Kicks a player from the network.
     *
     * <p>The request is routed through the controller.
     *
     * @param uniqueId the player's UUID
     * @param reason the kick reason, or null for none
     * @return a future containing true if the proxy kicked the player, false if the
     *         player is not online or the kick failed
     */
    CompletableFuture<Boolean> kick(UUID uniqueId, @Nullable Component reason);

    /**
     * Moves a player to a server.
     *
     * <p>A target from {@link ConnectTarget#registeredServerName(String)} goes straight to the player's
     * proxy. Every other target goes through the controller, which picks a game server and sends the
     * player's proxy only the server's ID. The proxy then needs a plugin that maps server IDs to its server
     * names in {@link app.simplecloud.api.proxy.ProxyServerNames}, such as server-connection {@code 1.2.0}
     * or newer; without one, every connect the controller passes on to the proxy answers
     * {@link ConnectStatus#SERVER_NOT_REGISTERED}.
     *
     * <p>A known outcome completes the future with a {@link ConnectOutcome} that holds its
     * {@link ConnectStatus}. The future fails with a
     * {@link app.simplecloud.api.CloudApiException} when the outcome is unknown or the request can't be
     * made:
     * <ul>
     *     <li>the controller finds the request invalid ({@code INVALID_REQUEST}), for example an empty name
     *     or an ID that is not a UUID;</li>
     *     <li>a persistent server and a group server share the server name ({@code CONFLICT});</li>
     *     <li>the player's proxy doesn't answer in time. The player may still have been moved. For a target
     *     from {@link ConnectTarget#registeredServerName(String)}, the wait is 30 seconds, and this is also
     *     how an offline player ends, because only the proxy that holds the player answers;</li>
     *     <li>the request can't be sent to the controller or over NATS;</li>
     *     <li>the controller fails, or the controller or proxy answers something this version doesn't know.</li>
     * </ul>
     * Only the reasons {@code INVALID_REQUEST} and {@code CONFLICT} are promised. The other failures may carry
     * any {@link app.simplecloud.api.CloudApiException.Reason}, and it can differ between targets.
     *
     * @param uniqueId the player's UUID
     * @param target where to send the player
     * @return a future containing the outcome
     * @throws NullPointerException if the player's UUID or the target is null
     * @throws IllegalArgumentException if the target doesn't come from a {@link ConnectTarget} factory method
     */
    CompletableFuture<ConnectOutcome> connectTo(UUID uniqueId, ConnectTarget target);

    /**
     * Connects a player to a server by the name the proxy registered it under, without the controller.
     *
     * @param uniqueId the player's UUID
     * @param serverName the name of the target server on the proxy
     * @return a future containing the connection result; a connect that fails, can't be sent or gets no
     * answer gives {@link CloudPlayer.ConnectResult#CONNECTION_FAILED}
     * @throws NullPointerException if the player's UUID or the server name is null
     * @deprecated Use {@link #connectTo(UUID, ConnectTarget)} with
     * {@link ConnectTarget#registeredServerName(String)}, whose {@link ConnectOutcome} says why a connect failed.
     */
    @Deprecated
    default CompletableFuture<CloudPlayer.ConnectResult> connectDirect(UUID uniqueId, String serverName) {
        return connectTo(uniqueId, ConnectTarget.registeredServerName(serverName))
                .handle(PlayerApi::toDirectConnectResult);
    }

    /**
     * Connects a player to a server by the name the proxy registered it under, exactly like
     * {@link #connectDirect(UUID, String)}.
     *
     * @param uniqueId the player's UUID
     * @param serverName the name of the target server on the proxy
     * @return a future containing the connection result
     * @throws NullPointerException if the player's UUID or the server name is null
     * @deprecated The name doesn't say which name it takes. Use {@link #connectTo(UUID, ConnectTarget)}
     * with {@link ConnectTarget#registeredServerName(String)} for the proxy's name, or with
     * {@link ConnectTarget#serverName(String)} for the cloud name.
     */
    @Deprecated
    default CompletableFuture<CloudPlayer.ConnectResult> connect(UUID uniqueId, String serverName) {
        return connectDirect(uniqueId, serverName);
    }

    /**
     * Connects a player to a server of the group with the given name, through the controller.
     *
     * @param uniqueId the player's UUID
     * @param groupName the name of the target server group, matched case-insensitively
     * @param selectionMode how the target server is chosen, or null for {@link ServerSelectionMode#RANDOM}
     * @return a future containing the connection result
     * @throws NullPointerException if the player's UUID or the group name is null
     * @deprecated The name doesn't say whether it takes a group name or ID. Use
     * {@link #connectTo(UUID, ConnectTarget)} with {@link ConnectTarget#groupName(String, ServerSelectionMode)}.
     */
    @Deprecated
    default CompletableFuture<CloudPlayer.ConnectResult> connectToGroup(
            UUID uniqueId,
            String groupName,
            @Nullable ServerSelectionMode selectionMode
    ) {
        ServerSelectionMode mode = selectionMode != null ? selectionMode : ServerSelectionMode.RANDOM;
        return connectTo(uniqueId, ConnectTarget.groupName(groupName, mode))
                .thenApply(outcome -> toConnectResult(outcome.getStatus()));
    }

    /**
     * Connects a player to a random server of the group with the given name, through the controller.
     *
     * @param uniqueId the player's UUID
     * @param groupName the name of the target server group, matched case-insensitively
     * @return a future containing the connection result
     * @throws NullPointerException if the player's UUID or the group name is null
     * @deprecated The name doesn't say whether it takes a group name or ID. Use
     * {@link #connectTo(UUID, ConnectTarget)} with {@link ConnectTarget#groupName(String)}.
     */
    @Deprecated
    default CompletableFuture<CloudPlayer.ConnectResult> connectToGroup(UUID uniqueId, String groupName) {
        return connectToGroup(uniqueId, groupName, ServerSelectionMode.RANDOM);
    }

    /**
     * Connects a player to the running server of a persistent server, through the controller.
     *
     * @param uniqueId the player's UUID
     * @param persistentServerId the UUID of the target persistent server
     * @return a future containing the connection result
     * @throws NullPointerException if the player's UUID or the persistent server ID is null
     * @deprecated The name doesn't say that it takes an ID. Use {@link #connectTo(UUID, ConnectTarget)} with
     * {@link ConnectTarget#persistentServerId(String)}.
     */
    @Deprecated
    default CompletableFuture<CloudPlayer.ConnectResult> connectToPersistentServer(
            UUID uniqueId,
            String persistentServerId
    ) {
        return connectTo(uniqueId, ConnectTarget.persistentServerId(persistentServerId))
                .thenApply(outcome -> toConnectResult(outcome.getStatus()));
    }

    /**
     * Maps a direct connect to the result {@link #connectDirect(UUID, String)} returned for it: it never
     * failed its future.
     */
    private static CloudPlayer.ConnectResult toDirectConnectResult(
            @Nullable ConnectOutcome outcome,
            @Nullable Throwable failure
    ) {
        if (failure != null) {
            return CloudPlayer.ConnectResult.CONNECTION_FAILED;
        }
        return toConnectResult(outcome.getStatus());
    }

    /**
     * Maps a status to the result the deprecated methods returned for it, so plugins built against them
     * never see a result they don't know.
     */
    private static CloudPlayer.ConnectResult toConnectResult(ConnectStatus status) {
        return switch (status) {
            case SUCCESS -> CloudPlayer.ConnectResult.SUCCESS;
            case ALREADY_CONNECTED -> CloudPlayer.ConnectResult.ALREADY_CONNECTED;
            case NO_SERVER_AVAILABLE, SERVER_NOT_REGISTERED, TARGET_NOT_FOUND ->
                    CloudPlayer.ConnectResult.SERVER_NOT_FOUND;
            case PLAYER_NOT_ONLINE -> CloudPlayer.ConnectResult.PLAYER_NOT_FOUND;
            case FAILED -> CloudPlayer.ConnectResult.CONNECTION_FAILED;
        };
    }
}
