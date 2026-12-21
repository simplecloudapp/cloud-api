package app.simplecloud.api.internal.event.player;

import app.simplecloud.api.event.player.PlayerDisconnectEvent;
import app.simplecloud.api.player.CloudPlayer;

import java.time.Instant;
import java.util.UUID;

class PlayerDisconnectEventImpl implements PlayerDisconnectEvent {
    private final build.buf.gen.simplecloud.player.v2.PlayerDisconnectEvent delegate;
    private final EventPlayerFactory playerFactory;
    private CloudPlayer player;

    PlayerDisconnectEventImpl(build.buf.gen.simplecloud.player.v2.PlayerDisconnectEvent delegate, EventPlayerFactory playerFactory) {
        this.delegate = delegate;
        this.playerFactory = playerFactory;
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
    public String getProxyName() {
        return PlayerEventMapper.emptyToNull(delegate.getProxyName());
    }

    @Override
    public String getServerName() {
        return PlayerEventMapper.emptyToNull(delegate.getServerName());
    }

    @Override
    public long getSessionDurationSeconds() {
        return delegate.getSessionDurationSeconds();
    }

    @Override
    public CloudPlayer getPlayer() {
        if (player == null && delegate.hasConfig()) {
            player = playerFactory.createPlayer(delegate.getNetworkId(), delegate.getConfig(), false);
        }
        return player;
    }
}
