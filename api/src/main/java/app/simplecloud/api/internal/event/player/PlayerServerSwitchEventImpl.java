package app.simplecloud.api.internal.event.player;

import app.simplecloud.api.event.player.PlayerServerSwitchEvent;
import app.simplecloud.api.player.CloudPlayer;

import java.time.Instant;
import java.util.UUID;

class PlayerServerSwitchEventImpl implements PlayerServerSwitchEvent {
    private final build.buf.gen.simplecloud.player.v2.PlayerServerSwitchEvent delegate;
    private final EventPlayerFactory playerFactory;
    private CloudPlayer player;

    PlayerServerSwitchEventImpl(build.buf.gen.simplecloud.player.v2.PlayerServerSwitchEvent delegate, EventPlayerFactory playerFactory) {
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
    public String getPreviousServerName() {
        return PlayerEventMapper.emptyToNull(delegate.getPreviousServerName());
    }

    @Override
    public String getNewServerName() {
        return delegate.getNewServerName();
    }

    @Override
    public CloudPlayer getPlayer() {
        if (player == null && delegate.hasConfig()) {
            player = playerFactory.createPlayer(delegate.getNetworkId(), delegate.getConfig(), true);
        }
        return player;
    }
}
