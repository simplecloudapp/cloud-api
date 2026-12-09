package app.simplecloud.api.internal.event.player;

import app.simplecloud.api.event.player.PlayerDisconnectEvent;
import app.simplecloud.api.player.CloudPlayer;
import app.simplecloud.api.player.PlayerApi;
import io.nats.client.Connection;
import org.jetbrains.annotations.Nullable;

import java.time.Instant;
import java.util.UUID;

final class PlayerDisconnectEventImpl implements PlayerDisconnectEvent {
    private final build.buf.gen.simplecloud.player.v2.PlayerDisconnectEvent delegate;
    private final PlayerApi playerApi;
    private final Connection nats;
    private volatile @Nullable CloudPlayer player;

    PlayerDisconnectEventImpl(
            build.buf.gen.simplecloud.player.v2.PlayerDisconnectEvent delegate, PlayerApi playerApi, Connection nats) {
        this.delegate = delegate;
        this.playerApi = playerApi;
        this.nats = nats;
    }

    @Override
    public String getNetworkId() {
        return delegate.getNetworkId();
    }

    @Override
    public UUID getPlayerId() {
        return UUID.fromString(delegate.getPlayerId());
    }

    @Override
    public String getTimestamp() {
        return Instant.ofEpochMilli(delegate.getTimestamp()).toString();
    }

    @Override
    public @Nullable String getProxyName() {
        return PlayerEventModelMapper.emptyToNull(delegate.getProxyName());
    }

    @Override
    public @Nullable String getServerName() {
        return PlayerEventModelMapper.emptyToNull(delegate.getServerName());
    }

    @Override
    public long getSessionDurationSeconds() {
        return delegate.getSessionDurationSeconds();
    }

    @Override
    public @Nullable CloudPlayer getPlayer() {
        if (player == null && delegate.hasConfig()) {
            player = PlayerEventModelMapper.mapPlayer(
                    playerApi, nats, delegate.getNetworkId(), delegate.getConfig(), false);
        }
        return player;
    }
}
