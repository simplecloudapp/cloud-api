package app.simplecloud.api.internal.event.player;

import app.simplecloud.api.event.player.PlayerProfileChangedEvent;
import app.simplecloud.api.player.PlayerProfile;
import org.jetbrains.annotations.Nullable;

import java.time.Instant;
import java.util.UUID;

final class PlayerProfileChangedEventImpl implements PlayerProfileChangedEvent {
    private final build.buf.gen.simplecloud.player.v2.PlayerProfileChangedEvent delegate;

    PlayerProfileChangedEventImpl(build.buf.gen.simplecloud.player.v2.PlayerProfileChangedEvent delegate) {
        this.delegate = delegate;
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
    public @Nullable PlayerProfile getOldProfile() {
        return delegate.hasOldProfile() ? PlayerEventModelMapper.mapProfile(delegate.getOldProfile()) : null;
    }

    @Override
    public @Nullable PlayerProfile getNewProfile() {
        return delegate.hasNewProfile() ? PlayerEventModelMapper.mapProfile(delegate.getNewProfile()) : null;
    }
}
