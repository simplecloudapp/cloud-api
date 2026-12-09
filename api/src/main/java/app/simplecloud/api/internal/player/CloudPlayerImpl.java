package app.simplecloud.api.internal.player;

import app.simplecloud.api.internal.integration.adventure.RemoteAudience;
import app.simplecloud.api.player.CloudPlayer;
import app.simplecloud.api.player.ConnectOutcome;
import app.simplecloud.api.player.ConnectTarget;
import app.simplecloud.api.player.PlayerApi;
import app.simplecloud.api.player.ServerSelectionMode;
import io.nats.client.Connection;
import net.kyori.adventure.audience.Audience;
import net.kyori.adventure.audience.ForwardingAudience;
import net.kyori.adventure.text.Component;
import org.jetbrains.annotations.Nullable;
import org.jspecify.annotations.NonNull;

import java.util.Collections;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

public final class CloudPlayerImpl implements CloudPlayer, ForwardingAudience.Single {

    private final PlayerApi playerApi;
    private final Audience audience;

    private final UUID uniqueId;
    private final String name;
    private final @Nullable String displayName;

    private final @Nullable String connectedProxyName;

    private final @Nullable String connectedServerName;

    private final boolean online;
    private final long onlineTimeSeconds;

    private final @Nullable String sessionId;

    private final @Nullable String firstSeen;

    private final @Nullable String lastSeen;

    private final Map<String, String> properties;

    public CloudPlayerImpl(
            PlayerApi playerApi,
            Connection nats,
            String networkId,
            UUID uniqueId,
            String name,
            @Nullable String displayName,
            @Nullable String connectedProxyName,
            @Nullable String connectedServerName,
            boolean online,
            long onlineTimeSeconds,
            @Nullable String sessionId,
            @Nullable String firstSeen,
            @Nullable String lastSeen,
            Map<String, String> properties) {
        this.playerApi = playerApi;
        this.audience = RemoteAudience.builder(nats, networkId).forPlayer(uniqueId);
        this.uniqueId = uniqueId;
        this.name = name;
        this.displayName = displayName;
        this.connectedProxyName = connectedProxyName;
        this.connectedServerName = connectedServerName;
        this.online = online;
        this.onlineTimeSeconds = onlineTimeSeconds;
        this.sessionId = sessionId;
        this.firstSeen = firstSeen;
        this.lastSeen = lastSeen;
        if (properties == null || properties.isEmpty()) {
            this.properties = Collections.emptyMap();
        } else {
            this.properties = Map.copyOf(properties);
        }
    }

    @Override
    public @NonNull Audience audience() {
        return audience;
    }

    @Override
    public UUID getUniqueId() {
        return uniqueId;
    }

    @Override
    public String getName() {
        return name;
    }

    @Override
    public @Nullable String getDisplayName() {
        return displayName;
    }

    @Override
    public @Nullable String getConnectedProxyName() {
        return connectedProxyName;
    }

    @Override
    public @Nullable String getConnectedServerName() {
        return connectedServerName;
    }

    @Override
    public boolean isOnline() {
        return online;
    }

    @Override
    public long getOnlineTimeSeconds() {
        return onlineTimeSeconds;
    }

    @Override
    public @Nullable String getSessionId() {
        return sessionId;
    }

    @Override
    public @Nullable String getFirstSeen() {
        return firstSeen;
    }

    @Override
    public @Nullable String getLastSeen() {
        return lastSeen;
    }

    @Override
    public Map<String, String> getProperties() {
        return properties;
    }

    @Override
    public CompletableFuture<Boolean> kick(Component reason) {
        return playerApi.kick(uniqueId, reason);
    }

    @Override
    public CompletableFuture<ConnectOutcome> connectTo(ConnectTarget target) {
        return playerApi.connectTo(uniqueId, target);
    }

    @Override
    @Deprecated(forRemoval = true)
    public CompletableFuture<ConnectResult> connectDirect(String serverName) {
        return playerApi.connectDirect(uniqueId, serverName);
    }

    @Override
    @Deprecated(forRemoval = true)
    public CompletableFuture<ConnectResult> connect(String serverName) {
        return playerApi.connect(uniqueId, serverName);
    }

    @Override
    @Deprecated(forRemoval = true)
    public CompletableFuture<ConnectResult> connectToGroup(
            String groupName, @Nullable ServerSelectionMode selectionMode) {
        return playerApi.connectToGroup(uniqueId, groupName, selectionMode);
    }

    @Override
    @Deprecated(forRemoval = true)
    public CompletableFuture<ConnectResult> connectToPersistentServer(String persistentServerId) {
        return playerApi.connectToPersistentServer(uniqueId, persistentServerId);
    }
}
