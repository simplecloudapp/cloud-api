package app.simplecloud.api.internal.event.group;

import app.simplecloud.api.event.group.GroupDeletedEvent;
import app.simplecloud.api.group.Group;
import app.simplecloud.api.internal.event.server.ServerEventModelMapper;
import build.buf.gen.simplecloud.controller.v2.ServerGroupDeletedEvent;
import org.jetbrains.annotations.Nullable;

import java.time.Instant;

final class GroupDeletedEventImpl implements GroupDeletedEvent {
    private final ServerGroupDeletedEvent delegate;

    GroupDeletedEventImpl(ServerGroupDeletedEvent delegate) {
        this.delegate = delegate;
    }

    @Override
    public String getNetworkId() {
        return delegate.getNetworkId();
    }

    @Override
    public String getServerGroupId() {
        return delegate.getServerGroupId();
    }

    @Override
    public @Nullable String getName() {
        String name = delegate.getName();
        return name.isEmpty() ? null : name;
    }

    @Override
    public @Nullable Group getGroup() {
        if (!delegate.hasConfig() || !delegate.getConfig().hasBaseConfig()) {
            return null;
        }
        return ServerEventModelMapper.mapGroup(
                delegate.getServerGroupId(), delegate.getConfig(), delegate.getTimestamp());
    }

    @Override
    public String getTimestamp() {
        return Instant.ofEpochSecond(delegate.getTimestamp()).toString();
    }
}
