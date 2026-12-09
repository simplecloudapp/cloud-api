package app.simplecloud.api.internal.event.player;

import app.simplecloud.api.event.player.PlayerKickEvent;
import app.simplecloud.api.player.CloudPlayer;
import app.simplecloud.api.player.PlayerApi;
import io.nats.client.Connection;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.gson.GsonComponentSerializer;
import org.jetbrains.annotations.Nullable;

import java.time.Instant;
import java.util.UUID;

final class PlayerKickEventImpl implements PlayerKickEvent {
    private final build.buf.gen.simplecloud.player.v2.PlayerKickEvent delegate;
    private final PlayerApi playerApi;
    private final Connection nats;
    private volatile @Nullable CloudPlayer player;

    PlayerKickEventImpl(
            build.buf.gen.simplecloud.player.v2.PlayerKickEvent delegate, PlayerApi playerApi, Connection nats) {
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
    public @Nullable String getServerName() {
        return PlayerEventModelMapper.emptyToNull(delegate.getServerName());
    }

    @Override
    public @Nullable Component getReason() {
        if (!delegate.hasKickReason() || delegate.getKickReason().getJson().isEmpty()) {
            return null;
        }
        return GsonComponentSerializer.gson()
                .deserialize(delegate.getKickReason().getJson());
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
