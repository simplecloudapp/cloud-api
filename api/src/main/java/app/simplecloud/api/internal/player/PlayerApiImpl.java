package app.simplecloud.api.internal.player;

import app.simplecloud.api.CloudApiException;
import app.simplecloud.api.CloudApiOptions;
import app.simplecloud.api.internal.nats.NatsClient;
import app.simplecloud.api.internal.web.ApiClients;
import app.simplecloud.api.internal.web.ApiErrors;
import app.simplecloud.api.internal.web.ControllerCalls;
import app.simplecloud.api.internal.web.Identifiers;
import app.simplecloud.api.player.CloudPlayer;
import app.simplecloud.api.player.ConnectOutcome;
import app.simplecloud.api.player.ConnectTarget;
import app.simplecloud.api.player.PlayerApi;
import app.simplecloud.api.player.PlayerClientSettings;
import app.simplecloud.api.player.PlayerProfile;
import app.simplecloud.api.player.PlayerQuery;
import app.simplecloud.api.player.PlayerSession;
import app.simplecloud.api.player.ServerSelectionMode;
import app.simplecloud.api.player.UpdateClientSettingsRequest;
import app.simplecloud.api.web.ApiClient;
import app.simplecloud.api.web.ApiException;
import app.simplecloud.api.web.apis.PlayersApi;
import app.simplecloud.api.web.models.ModelsConnectPlayerRequest;
import app.simplecloud.api.web.models.ModelsConnectPlayerResponse;
import app.simplecloud.api.web.models.ModelsCurrentSessionResponse;
import app.simplecloud.api.web.models.ModelsDeletePlayerPropertiesRequest;
import app.simplecloud.api.web.models.ModelsKickPlayerRequest;
import app.simplecloud.api.web.models.ModelsKickPlayerResponse;
import app.simplecloud.api.web.models.ModelsListPlayerProfilesResponse;
import app.simplecloud.api.web.models.ModelsListPlayerSessionsResponse;
import app.simplecloud.api.web.models.ModelsListPlayersResponse;
import app.simplecloud.api.web.models.ModelsOnlinePlayerCountResponse;
import app.simplecloud.api.web.models.ModelsOnlinePlayerResponse;
import app.simplecloud.api.web.models.ModelsOnlinePlayersResponse;
import app.simplecloud.api.web.models.ModelsPatchPlayerRequest;
import app.simplecloud.api.web.models.ModelsPlayerClientSettingsResponse;
import app.simplecloud.api.web.models.ModelsPlayerOnlineTimeResponse;
import app.simplecloud.api.web.models.ModelsPlayerProfileResponse;
import app.simplecloud.api.web.models.ModelsPlayerPropertiesResponse;
import app.simplecloud.api.web.models.ModelsPlayerResponse;
import app.simplecloud.api.web.models.ModelsPlayerSessionResponse;
import app.simplecloud.api.web.models.ModelsUpdateClientSettingsRequest;
import app.simplecloud.api.web.models.ModelsUpdateClientSettingsResponse;
import app.simplecloud.api.web.models.ModelsUpdatePlayerPropertiesRequest;
import app.simplecloud.api.web.models.ModelsUpdatePlayerPropertiesResponse;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.gson.GsonComponentSerializer;
import org.jetbrains.annotations.Nullable;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.concurrent.ForkJoinPool;

public class PlayerApiImpl implements PlayerApi {

    private static final int MAX_PAGE_SIZE = 100;

    private final String networkId;
    private final NatsClient nats;
    private final PlayersApi playersApi;
    private final ControllerCalls controller;
    private final PlayerProxyClient playerProxy;
    private final Executor executor;

    public PlayerApiImpl(CloudApiOptions options, NatsClient nats) {
        this(options, nats, ApiClients.create(options));
    }

    public PlayerApiImpl(CloudApiOptions options, NatsClient nats, ApiClient httpClient) {
        this(options, nats, httpClient, ForkJoinPool.commonPool());
    }

    public PlayerApiImpl(CloudApiOptions options, NatsClient nats, ApiClient httpClient, Executor executor) {
        this(options, nats, new PlayersApi(httpClient), executor);
    }

    PlayerApiImpl(CloudApiOptions options, NatsClient nats, PlayersApi playersApi) {
        this(options, nats, playersApi, ForkJoinPool.commonPool());
    }

    PlayerApiImpl(CloudApiOptions options, NatsClient nats, PlayersApi playersApi, Executor executor) {
        this.networkId = options.getNetworkId();
        this.nats = nats;
        this.playersApi = playersApi;
        this.playersApi.setCustomBaseUrl(options.getControllerUrl());
        this.controller = new ControllerCalls(executor);
        this.playerProxy = new PlayerProxyClient(nats, networkId);
        this.executor = executor;
    }

    @Override
    public CompletableFuture<CloudPlayer> get(UUID uniqueId) {
        return find(uniqueId).thenApply(player -> player.orElseThrow(
                () -> ApiErrors.notFound("Player '" + uniqueId + "' not found")
        ));
    }

    @Override
    public CompletableFuture<CloudPlayer> get(String name) {
        return find(name).thenApply(player -> player.orElseThrow(
                () -> ApiErrors.notFound("Player '" + name + "' not found")
        ));
    }

    @Override
    public CompletableFuture<Optional<CloudPlayer>> find(UUID uniqueId) {
        return controller.callOrEmptyIfNotFound(() -> {
            ModelsPlayerResponse response = playersApi.getPlayer(networkId, uniqueId.toString());
            return response != null ? toCloudPlayer(response) : null;
        });
    }

    @Override
    public CompletableFuture<Optional<CloudPlayer>> find(String name) {
        if (!Identifiers.isPlayerName(name)) {
            return CompletableFuture.completedFuture(Optional.empty());
        }
        return controller.callOrEmptyIfNotFound(() -> {
            ModelsPlayerResponse response = playersApi.getPlayerByName(networkId, name);
            return response != null ? toCloudPlayer(response) : null;
        });
    }

    @Override
    public CompletableFuture<List<CloudPlayer>> getOnlinePlayers() {
        return getOnlinePlayers(null);
    }

    @Override
    public CompletableFuture<List<CloudPlayer>> getOnlinePlayers(@Nullable String serverName) {
        return controller.call(() -> {
            ModelsOnlinePlayersResponse response = playersApi.listOnlinePlayers(networkId, serverName);
            if (response.getPlayers() == null) {
                return List.of();
            }

            List<CloudPlayer> players = new ArrayList<>();
            for (ModelsOnlinePlayerResponse player : response.getPlayers()) {
                players.add(PlayerModelMapper.mapPlayer(this, nats, networkId, player));
            }
            return players;
        });
    }

    @Override
    public CompletableFuture<List<CloudPlayer>> list(@Nullable PlayerQuery query) {
        PlayerListRequest request = PlayerListRequest.capture(query);
        return controller.call(() -> {
            Integer onlineTimeMin = toControllerOnlineTimeSeconds(request.onlineTimeSecondsMin());
            Integer onlineTimeMax = toControllerOnlineTimeSeconds(request.onlineTimeSecondsMax());
            ModelsListPlayersResponse response = playersApi.listPlayers(
                    networkId,
                    request.online(),
                    request.serverName(),
                    request.proxyName(),
                    request.playerIds(),
                    toOffsetDateTime(request.firstSeenFrom()),
                    toOffsetDateTime(request.firstSeenTo()),
                    toOffsetDateTime(request.lastSeenFrom()),
                    toOffsetDateTime(request.lastSeenTo()),
                    onlineTimeMin,
                    onlineTimeMax,
                    request.search(),
                    request.sortBy(),
                    request.sortOrder(),
                    request.limit(),
                    request.offset()
            );

            List<CloudPlayer> players = new ArrayList<>();
            if (response.getPlayers() != null) {
                for (ModelsPlayerResponse player : response.getPlayers()) {
                    players.add(toCloudPlayer(player));
                }
            }
            return players;
        });
    }

    @Override
    public CompletableFuture<Integer> getOnlinePlayerCount() {
        return controller.call(() -> {
            ModelsOnlinePlayerCountResponse response = playersApi.getOnlinePlayerCount(networkId);
            return response.getCount() != null ? response.getCount() : 0;
        });
    }

    @Override
    public CompletableFuture<Long> getOnlineTimeSeconds(UUID uniqueId) {
        return controller.call(() -> {
            ModelsPlayerOnlineTimeResponse response = playersApi.getPlayerOnlineTime(
                    networkId,
                    uniqueId.toString()
            );

            if (response == null || response.getOnlineTimeSeconds() == null) {
                return 0L;
            }
            return response.getOnlineTimeSeconds().longValue();
        });
    }

    @Override
    public CompletableFuture<CloudPlayer> setOnlineTimeSeconds(UUID uniqueId, long seconds) {
        return controller.call(() -> {
            // Validated inside the call, so an out-of-range value fails the returned future.
            int controllerSeconds = toControllerOnlineTimeSeconds(seconds);
            ModelsPatchPlayerRequest request = new ModelsPatchPlayerRequest().onlineTimeSeconds(controllerSeconds);
            return patchPlayer(uniqueId, request);
        });
    }

    @Override
    public CompletableFuture<CloudPlayer> resetFirstSeen(UUID uniqueId) {
        ModelsPatchPlayerRequest request = new ModelsPatchPlayerRequest().resetFirstSeen(true);
        return controller.call(() -> patchPlayer(uniqueId, request));
    }

    @Override
    public CompletableFuture<CloudPlayer> resetLastSeen(UUID uniqueId) {
        ModelsPatchPlayerRequest request = new ModelsPatchPlayerRequest().resetLastSeen(true);
        return controller.call(() -> patchPlayer(uniqueId, request));
    }

    private CloudPlayer patchPlayer(UUID uniqueId, ModelsPatchPlayerRequest request) throws ApiException {
        ModelsPlayerResponse response = playersApi.patchPlayer(
                networkId,
                uniqueId.toString(),
                request
        );
        return toCloudPlayer(response);
    }

    @Override
    public CompletableFuture<Map<String, String>> getPlayerProperties(UUID uniqueId) {
        return controller.call(() -> fetchPlayerProperties(uniqueId));
    }

    @Override
    public CompletableFuture<Map<String, String>> setPlayerProperties(UUID uniqueId, Map<String, String> properties) {
        return controller.call(() -> {
            ModelsUpdatePlayerPropertiesRequest request = new ModelsUpdatePlayerPropertiesRequest();
            request.setProperties(properties);

            ModelsUpdatePlayerPropertiesResponse response = playersApi.updatePlayerProperties(
                    networkId,
                    uniqueId.toString(),
                    request
            );
            return toPropertiesMap(response.getProperties());
        });
    }

    @Override
    public CompletableFuture<Map<String, String>> updatePlayerProperties(UUID uniqueId, Map<String, String> properties) {
        return controller.call(() -> {
            ModelsUpdatePlayerPropertiesRequest request = new ModelsUpdatePlayerPropertiesRequest();
            request.setProperties(properties);

            ModelsUpdatePlayerPropertiesResponse response = playersApi.patchPlayerProperties(
                    networkId,
                    uniqueId.toString(),
                    request
            );
            return toPropertiesMap(response.getProperties());
        });
    }

    @Override
    public CompletableFuture<Map<String, String>> deletePlayerProperties(UUID uniqueId, List<String> keys) {
        return controller.call(() -> {
            ModelsDeletePlayerPropertiesRequest request = new ModelsDeletePlayerPropertiesRequest();
            request.setKeys(keys);

            playersApi.deletePlayerProperties(
                    networkId,
                    uniqueId.toString(),
                    request
            );
            return fetchPlayerProperties(uniqueId);
        });
    }

    @Override
    public CompletableFuture<List<PlayerProfile>> getProfiles(UUID uniqueId, int limit, int offset) {
        return controller.call(() -> {
            validatePagination(limit, offset);
            ModelsListPlayerProfilesResponse response = playersApi.listPlayerProfiles(
                    networkId,
                    uniqueId.toString(),
                    limit,
                    offset
            );

            List<PlayerProfile> profiles = new ArrayList<>();
            if (response.getProfiles() != null) {
                for (ModelsPlayerProfileResponse profile : response.getProfiles()) {
                    profiles.add(PlayerModelMapper.mapProfile(profile));
                }
            }
            return profiles;
        });
    }

    @Override
    public CompletableFuture<PlayerProfile> getLatestProfile(UUID uniqueId) {
        return findLatestProfile(uniqueId).thenApply(profile -> profile.orElseThrow(
                () -> ApiErrors.notFound("No profile recorded for player '" + uniqueId + "'")
        ));
    }

    @Override
    public CompletableFuture<Optional<PlayerProfile>> findLatestProfile(UUID uniqueId) {
        return controller.callOrEmptyIfNotFound(() -> {
            ModelsPlayerProfileResponse response = playersApi.getLatestPlayerProfile(
                    networkId,
                    uniqueId.toString()
            );
            return response != null ? PlayerModelMapper.mapProfile(response) : null;
        });
    }

    @Override
    public CompletableFuture<List<PlayerSession>> getSessions(UUID uniqueId, int limit, int offset) {
        return controller.call(() -> {
            validatePagination(limit, offset);
            ModelsListPlayerSessionsResponse response = playersApi.listPlayerSessions(
                    networkId,
                    uniqueId.toString(),
                    limit,
                    offset
            );

            List<PlayerSession> sessions = new ArrayList<>();
            if (response.getSessions() != null) {
                for (ModelsPlayerSessionResponse session : response.getSessions()) {
                    sessions.add(PlayerModelMapper.mapSession(session, null));
                }
            }
            return sessions;
        });
    }

    @Override
    public CompletableFuture<PlayerSession> getCurrentSession(UUID uniqueId) {
        return findCurrentSession(uniqueId).thenApply(session -> session.orElseThrow(
                () -> ApiErrors.notFound("Player '" + uniqueId + "' has no active session")
        ));
    }

    @Override
    public CompletableFuture<Optional<PlayerSession>> findCurrentSession(UUID uniqueId) {
        return controller.callOrEmptyIfNotFound(() -> {
            ModelsCurrentSessionResponse response = playersApi.getCurrentSession(
                    networkId,
                    uniqueId.toString()
            );
            if (response == null || response.getSession() == null) {
                return null;
            }
            return PlayerModelMapper.mapSession(response.getSession(), response.getSettings());
        });
    }

    @Override
    public CompletableFuture<PlayerClientSettings> getClientSettings(UUID uniqueId) {
        return findClientSettings(uniqueId).thenApply(settings -> settings.orElseThrow(
                () -> ApiErrors.notFound("No client settings for player '" + uniqueId + "'")
        ));
    }

    @Override
    public CompletableFuture<Optional<PlayerClientSettings>> findClientSettings(UUID uniqueId) {
        return controller.callOrEmptyIfNotFound(() -> {
            ModelsPlayerClientSettingsResponse response = playersApi.getClientSettings(
                    networkId,
                    uniqueId.toString()
            );
            return response != null ? PlayerModelMapper.mapClientSettings(response) : null;
        });
    }

    @Override
    public CompletableFuture<PlayerClientSettings> updateClientSettings(UUID uniqueId, UpdateClientSettingsRequest request) {
        return controller.call(() -> {
            if (request == null) {
                throw new IllegalArgumentException("request must not be null");
            }

            ModelsUpdateClientSettingsRequest body = PlayerModelMapper.mapClientSettingsUpdate(request);
            ModelsUpdateClientSettingsResponse response = playersApi.updateClientSettings(
                    networkId,
                    uniqueId.toString(),
                    body
            );
            if (response.getSettings() == null) {
                throw new CloudApiException(
                        CloudApiException.Reason.UNKNOWN,
                        "Controller did not return updated client settings: " + response.getMessage()
                );
            }
            return PlayerModelMapper.mapClientSettings(response.getSettings());
        });
    }

    @Override
    public CompletableFuture<Boolean> kick(UUID uniqueId, @Nullable Component reason) {
        return controller.call(() -> {
            ModelsKickPlayerRequest request = new ModelsKickPlayerRequest();
            if (reason != null) {
                request.setReason(GsonComponentSerializer.gson().serialize(reason));
            }

            try {
                ModelsKickPlayerResponse response = playersApi.kickPlayer(
                        networkId,
                        uniqueId.toString(),
                        request
                );
                return Boolean.TRUE.equals(response.getSuccess());
            } catch (ApiException e) {
                if (e.getCode() == 404) {
                    return false;
                }
                throw e;
            }
        });
    }

    @Override
    public CompletableFuture<ConnectOutcome> connectTo(UUID uniqueId, ConnectTarget target) {
        Objects.requireNonNull(uniqueId, "uniqueId");
        Objects.requireNonNull(target, "target");
        ConnectTargetImpl targetImpl = requireFactoryTarget(target);
        String nameOrId = targetImpl.nameOrId();
        String selectionMode = selectionModeName(targetImpl);
        return switch (targetImpl.kind()) {
            case REGISTERED_SERVER_NAME -> connectViaProxy(uniqueId, nameOrId);
            case SERVER_ID -> connectViaController(
                    uniqueId,
                    new ModelsConnectPlayerRequest().serverId(nameOrId)
            );
            case SERVER_NAME -> connectViaController(
                    uniqueId,
                    new ModelsConnectPlayerRequest().serverName(nameOrId)
            );
            case GROUP_ID -> connectViaController(
                    uniqueId,
                    new ModelsConnectPlayerRequest().serverGroupId(nameOrId).selectionMode(selectionMode)
            );
            case GROUP_NAME -> connectViaController(
                    uniqueId,
                    new ModelsConnectPlayerRequest().serverGroupName(nameOrId).selectionMode(selectionMode)
            );
            case PERSISTENT_SERVER_ID -> connectViaController(
                    uniqueId,
                    new ModelsConnectPlayerRequest().persistentServerId(nameOrId)
            );
        };
    }

    /**
     * Returns the target as the record the factory methods create. Plugins don't implement ConnectTarget.
     */
    private static ConnectTargetImpl requireFactoryTarget(ConnectTarget target) {
        if (target instanceof ConnectTargetImpl targetImpl) {
            return targetImpl;
        }
        String message = "A ConnectTarget must come from its factory methods, but was "
                + target.getClass().getName();
        throw new IllegalArgumentException(message);
    }

    /**
     * Returns the target's selection mode for the request, or null, which leaves the choice to the controller.
     */
    private static @Nullable String selectionModeName(ConnectTargetImpl target) {
        ServerSelectionMode selectionMode = target.selectionMode();
        return selectionMode != null ? selectionMode.name() : null;
    }

    private CompletableFuture<ConnectOutcome> connectViaProxy(UUID uniqueId, String registeredServerName) {
        return CompletableFuture.supplyAsync(
                () -> playerProxy.requestConnect(uniqueId, registeredServerName),
                executor
        );
    }

    private CompletableFuture<ConnectOutcome> connectViaController(UUID uniqueId, ModelsConnectPlayerRequest request) {
        return controller.call(() -> {
            try {
                ModelsConnectPlayerResponse response = playersApi.connectPlayer(networkId, uniqueId.toString(), request);
                return PlayerModelMapper.mapConnectOutcome(response);
            } catch (ApiException e) {
                if (e.getCode() == 404) {
                    return PlayerModelMapper.mapConnectNotFound(e);
                }
                throw e;
            }
        });
    }

    private CloudPlayer toCloudPlayer(ModelsPlayerResponse response) {
        return PlayerModelMapper.mapPlayer(this, nats, networkId, response);
    }

    private Map<String, String> fetchPlayerProperties(UUID uniqueId) throws ApiException {
        ModelsPlayerPropertiesResponse response = playersApi.getPlayerProperties(
                networkId,
                uniqueId.toString()
        );
        return toPropertiesMap(response.getProperties());
    }

    private static Map<String, String> toPropertiesMap(Map<String, String> properties) {
        return properties != null ? properties : new HashMap<>();
    }

    private static void validatePagination(int limit, int offset) {
        if (limit < 1 || limit > MAX_PAGE_SIZE) {
            throw new IllegalArgumentException("limit must be between 1 and " + MAX_PAGE_SIZE);
        }
        if (offset < 0) {
            throw new IllegalArgumentException("offset must be >= 0");
        }
    }

    private static OffsetDateTime toOffsetDateTime(Instant instant) {
        return instant != null ? OffsetDateTime.ofInstant(instant, ZoneOffset.UTC) : null;
    }

    private static Integer toControllerOnlineTimeSeconds(Long seconds) {
        return seconds != null ? toControllerOnlineTimeSeconds(seconds.longValue()) : null;
    }

    private static int toControllerOnlineTimeSeconds(long seconds) {
        if (seconds < 0 || seconds > Integer.MAX_VALUE) {
            throw new IllegalArgumentException("seconds must be between 0 and " + Integer.MAX_VALUE);
        }
        return (int) seconds;
    }
}
