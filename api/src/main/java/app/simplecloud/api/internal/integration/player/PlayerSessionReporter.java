package app.simplecloud.api.internal.integration.player;

import app.simplecloud.api.internal.nats.NatsClient;
import app.simplecloud.api.player.PlayerClientSettings;
import build.buf.gen.simplecloud.player.v2.*;
import com.google.protobuf.MessageLite;
import io.nats.client.Message;

import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.Executor;
import java.util.concurrent.TimeoutException;

/**
 * Reports player sessions on this proxy to the controller: logins, disconnects, server switches and client settings.
 */
public class PlayerSessionReporter {

    private static final Duration REQUEST_TIMEOUT = Duration.ofSeconds(30);

    private final NatsClient natsClient;
    private final String networkId;
    private final Executor executor;

    public PlayerSessionReporter(NatsClient natsClient, String networkId, Executor executor) {
        this.natsClient = natsClient;
        this.networkId = networkId;
        this.executor = executor;
    }

    /**
     * Answers the ID of the new session. Fails the future with the reason if the controller rejects the login or no
     * valid reply is received.
     */
    public CompletableFuture<String> reportLogin(PlayerLogin login) {
        return CompletableFuture.supplyAsync(() -> requestLogin(login), executor);
    }

    /** Fails the future if the controller rejects the request or no valid reply is received. */
    public CompletableFuture<Void> reportDisconnect(UUID playerId) {
        return CompletableFuture.runAsync(() -> requestDisconnect(playerId), executor);
    }

    /** Fails the future if the controller rejects the request or no valid reply is received. */
    public CompletableFuture<Void> reportServerSwitch(UUID playerId, String newServerName) {
        return CompletableFuture.runAsync(() -> requestServerSwitch(playerId, newServerName), executor);
    }

    /** Fails the future if no reply is received. */
    public CompletableFuture<Void> reportClientSettings(String sessionId, PlayerClientSettings settings) {
        return CompletableFuture.runAsync(() -> requestClientSettings(sessionId, settings), executor);
    }

    private String requestLogin(PlayerLogin login) {
        try {
            byte[] reply = request("login", toLoginRequest(login));
            PlayerLoginResponse response = PlayerLoginResponse.parseFrom(reply);
            if (!response.getSuccess()) {
                throw new IllegalStateException(response.getErrorMessage());
            }
            return response.getSessionId();
        } catch (Exception failure) {
            restoreInterrupt(failure);
            throw new CompletionException(failure.getMessage(), failure);
        }
    }

    private void requestDisconnect(UUID playerId) {
        try {
            PlayerDisconnectRequest request = PlayerDisconnectRequest.newBuilder()
                    .setPlayerId(playerId.toString())
                    .build();
            byte[] reply = request("disconnect", request);
            PlayerDisconnectResponse response = PlayerDisconnectResponse.parseFrom(reply);
            if (!response.getSuccess()) {
                throw new IllegalStateException("Controller rejected the disconnect request");
            }
        } catch (Exception failure) {
            restoreInterrupt(failure);
            String message = "Failed to report the disconnect of player " + playerId + ": " + failure.getMessage();
            throw new CompletionException(message, failure);
        }
    }

    private void requestServerSwitch(UUID playerId, String newServerName) {
        try {
            PlayerServerSwitchRequest request = PlayerServerSwitchRequest.newBuilder()
                    .setPlayerId(playerId.toString())
                    .setNewServerName(newServerName)
                    .build();
            byte[] reply = request("switch", request);
            PlayerServerSwitchResponse response = PlayerServerSwitchResponse.parseFrom(reply);
            if (!response.getSuccess()) {
                throw new IllegalStateException("Controller rejected the server-switch request");
            }
        } catch (Exception failure) {
            restoreInterrupt(failure);
            String message = "Failed to report the switch of player " + playerId + " to server " + newServerName + ": "
                    + failure.getMessage();
            throw new CompletionException(message, failure);
        }
    }

    private void requestClientSettings(String sessionId, PlayerClientSettings settings) {
        try {
            request("settings", toClientSettingsRequest(sessionId, settings));
        } catch (Exception failure) {
            restoreInterrupt(failure);
            String message = "Failed to update client settings of session " + sessionId + ": " + failure.getMessage();
            throw new CompletionException(message, failure);
        }
    }

    /** Sends the request to the controller, and blocks until it answers. */
    private byte[] request(String action, MessageLite request) throws InterruptedException, TimeoutException {
        String subject = networkId + ".player." + action;
        Message reply = natsClient.request(subject, request.toByteArray(), REQUEST_TIMEOUT);
        if (reply == null) {
            throw new TimeoutException("No controller reply within " + REQUEST_TIMEOUT.toSeconds() + " seconds");
        }
        return reply.getData();
    }

    private static void restoreInterrupt(Exception failure) {
        if (failure instanceof InterruptedException) {
            Thread.currentThread().interrupt();
        }
    }

    private static PlayerLoginRequest toLoginRequest(PlayerLogin login) {
        PlayerLoginRequest.Builder request = PlayerLoginRequest.newBuilder()
                .setUniqueId(login.playerId().toString())
                .setName(login.name())
                .setDisplayName(login.displayName())
                .setConnectedProxyName(login.connectedProxyName())
                .setAddressHash(login.addressHash())
                .setClientLanguage(login.clientLanguage())
                .setClientVersion(login.clientVersion())
                .setOnlineMode(login.onlineMode());
        if (login.texture() != null) {
            request.setTexture(login.texture());
        }
        return request.build();
    }

    private static UpdateClientSettingsRequest toClientSettingsRequest(String sessionId, PlayerClientSettings settings) {
        var protoSettings = build.buf.gen.simplecloud.player.v2.PlayerClientSettings.newBuilder()
                .setSessionId(sessionId)
                .setChatMode(toProtoChatMode(settings.getChatMode()))
                .setMainHand(toProtoMainHand(settings.getMainHand()))
                .setViewDistance(settings.getViewDistance())
                .setChatColors(settings.hasChatColors())
                .setClientListingAllowed(settings.isClientListingAllowed())
                .addAllSkinParts(settings.getSkinParts());
        if (settings.getLocale() != null) {
            protoSettings.setLocale(settings.getLocale());
        }
        return UpdateClientSettingsRequest.newBuilder()
                .setSessionId(sessionId)
                .setSettings(protoSettings)
                .build();
    }

    private static ChatMode toProtoChatMode(PlayerClientSettings.ChatMode chatMode) {
        return switch (chatMode) {
            case ENABLED -> ChatMode.CHAT_MODE_ENABLED;
            case COMMANDS_ONLY -> ChatMode.CHAT_MODE_COMMANDS_ONLY;
            case HIDDEN -> ChatMode.CHAT_MODE_HIDDEN;
            default -> ChatMode.CHAT_MODE_UNSPECIFIED;
        };
    }

    private static MainHand toProtoMainHand(PlayerClientSettings.MainHand mainHand) {
        return switch (mainHand) {
            case LEFT -> MainHand.MAIN_HAND_LEFT;
            case RIGHT -> MainHand.MAIN_HAND_RIGHT;
            default -> MainHand.MAIN_HAND_UNSPECIFIED;
        };
    }
}
