package app.simplecloud.api.internal.player;

import app.simplecloud.api.internal.web.ControllerRequestRunner;
import app.simplecloud.api.player.ConnectOutcome;
import app.simplecloud.api.player.ConnectTarget;
import app.simplecloud.api.player.ServerSelectionMode;
import app.simplecloud.api.web.ApiException;
import app.simplecloud.api.web.apis.PlayersApi;
import app.simplecloud.api.web.models.ModelsConnectPlayerRequest;
import app.simplecloud.api.web.models.ModelsConnectPlayerResponse;
import org.jetbrains.annotations.Nullable;

import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;

/** Sends a player to a target, through the controller or straight through the player's proxy. */
final class PlayerConnector {

    private final String networkId;
    private final PlayersApi playersApi;
    private final ProxyConnectRequester proxyConnectRequester;
    private final ControllerRequestRunner requestRunner;
    private final Executor executor;

    PlayerConnector(
            String networkId,
            PlayersApi playersApi,
            ProxyConnectRequester proxyConnectRequester,
            ControllerRequestRunner requestRunner,
            Executor executor
    ) {
        this.networkId = networkId;
        this.playersApi = playersApi;
        this.proxyConnectRequester = proxyConnectRequester;
        this.requestRunner = requestRunner;
        this.executor = executor;
    }

    CompletableFuture<ConnectOutcome> connect(UUID uniqueId, ConnectTarget target) {
        ConnectTargetImpl factoryTarget = requireFactoryTarget(target);
        String nameOrId = factoryTarget.nameOrId();
        String selectionMode = findSelectionModeName(factoryTarget);
        return switch (factoryTarget.kind()) {
            case REGISTERED_SERVER_NAME -> connectThroughProxy(uniqueId, nameOrId);
            case SERVER_ID -> connectThroughController(
                    uniqueId,
                    new ModelsConnectPlayerRequest().serverId(nameOrId)
            );
            case SERVER_NAME -> connectThroughController(
                    uniqueId,
                    new ModelsConnectPlayerRequest().serverName(nameOrId)
            );
            case GROUP_ID -> connectThroughController(
                    uniqueId,
                    new ModelsConnectPlayerRequest().serverGroupId(nameOrId).selectionMode(selectionMode)
            );
            case GROUP_NAME -> connectThroughController(
                    uniqueId,
                    new ModelsConnectPlayerRequest().serverGroupName(nameOrId).selectionMode(selectionMode)
            );
            case PERSISTENT_SERVER_ID -> connectThroughController(
                    uniqueId,
                    new ModelsConnectPlayerRequest().persistentServerId(nameOrId)
            );
        };
    }

    /** Only the factory methods of {@link ConnectTarget} create targets. Plugins don't implement it. */
    private static ConnectTargetImpl requireFactoryTarget(ConnectTarget target) {
        if (target instanceof ConnectTargetImpl factoryTarget) {
            return factoryTarget;
        }
        String message = "A ConnectTarget must come from its factory methods, but was "
                + target.getClass().getName();
        throw new IllegalArgumentException(message);
    }

    /** Returns null for the controller's default. */
    private static @Nullable String findSelectionModeName(ConnectTargetImpl target) {
        ServerSelectionMode selectionMode = target.selectionMode();
        return selectionMode != null ? selectionMode.name() : null;
    }

    private CompletableFuture<ConnectOutcome> connectThroughProxy(UUID uniqueId, String registeredServerName) {
        return CompletableFuture.supplyAsync(
                () -> proxyConnectRequester.request(uniqueId, registeredServerName),
                executor
        );
    }

    private CompletableFuture<ConnectOutcome> connectThroughController(
            UUID uniqueId,
            ModelsConnectPlayerRequest request
    ) {
        return requestRunner.call(() -> requestConnect(uniqueId, request));
    }

    private ConnectOutcome requestConnect(UUID uniqueId, ModelsConnectPlayerRequest request) throws ApiException {
        try {
            ModelsConnectPlayerResponse response = playersApi.connectPlayer(networkId, uniqueId.toString(), request);
            return PlayerHttpMapper.mapConnectOutcome(response);
        } catch (ApiException e) {
            if (e.getCode() == 404) {
                return PlayerHttpMapper.mapConnectNotFound(e);
            }
            throw e;
        }
    }
}
