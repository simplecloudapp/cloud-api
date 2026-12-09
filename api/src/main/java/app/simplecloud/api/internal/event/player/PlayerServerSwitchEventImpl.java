package app.simplecloud.api.internal.event.player;

import app.simplecloud.api.event.player.PlayerServerSwitchEvent;
import app.simplecloud.api.player.CloudPlayer;
import app.simplecloud.api.player.PlayerApi;
import io.nats.client.Connection;
import org.jetbrains.annotations.Nullable;

import java.time.Instant;
import java.util.UUID;

final class PlayerServerSwitchEventImpl implements PlayerServerSwitchEvent {
    private final build.buf.gen.simplecloud.player.v2.PlayerServerSwitchEvent delegate;
    private final PlayerApi playerApi;
    private final Connection nats;
    private volatile @Nullable CloudPlayer player;

    PlayerServerSwitchEventImpl(
            build.buf.gen.simplecloud.player.v2.PlayerServerSwitchEvent delegate,
            PlayerApi playerApi,
            Connection nats) {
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
    public @Nullable String getPreviousServerName() {
        return PlayerEventModelMapper.emptyToNull(delegate.getPreviousServerName());
    }

    @Override
    public String getNewServerName() {
        return delegate.getNewServerName();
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
