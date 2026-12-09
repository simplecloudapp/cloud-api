package app.simplecloud.api.internal.event.player;

import app.simplecloud.api.event.player.PlayerLoginEvent;
import app.simplecloud.api.player.CloudPlayer;
import app.simplecloud.api.player.PlayerApi;
import io.nats.client.Connection;
import org.jetbrains.annotations.Nullable;

import java.time.Instant;
import java.util.UUID;

final class PlayerLoginEventImpl implements PlayerLoginEvent {
    private final build.buf.gen.simplecloud.player.v2.PlayerLoginEvent delegate;
    private final PlayerApi playerApi;
    private final Connection nats;
    private volatile @Nullable CloudPlayer player;

    PlayerLoginEventImpl(
            build.buf.gen.simplecloud.player.v2.PlayerLoginEvent delegate, PlayerApi playerApi, Connection nats) {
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
    public @Nullable String getSessionId() {
        String sessionId = PlayerEventModelMapper.emptyToNull(delegate.getSessionId());
        if (sessionId == null && delegate.hasConfig()) {
            return PlayerEventModelMapper.emptyToNull(delegate.getConfig().getSessionId());
        }
        return sessionId;
    }

    @Override
    public boolean isNewPlayer() {
        return delegate.getIsNewPlayer();
    }

    @Override
    public boolean isNameChanged() {
        return delegate.getNameChanged();
    }

    @Override
    public @Nullable CloudPlayer getPlayer() {
        if (player == null && delegate.hasConfig()) {
            player = PlayerEventModelMapper.mapPlayer(
                    playerApi, nats, delegate.getNetworkId(), delegate.getConfig(), true);
        }
        return player;
    }
}
