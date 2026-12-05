package app.simplecloud.api.internal.event.persistentserver;

import app.simplecloud.api.event.persistentserver.PersistentServerUpdatedEvent;
import app.simplecloud.api.internal.event.server.ServerEventModelMapper;
import app.simplecloud.api.persistentserver.PersistentServer;
import java.time.Instant;
import org.jetbrains.annotations.Nullable;

final class PersistentServerUpdatedEventImpl implements PersistentServerUpdatedEvent {
    private final build.buf.gen.simplecloud.controller.v2.PersistentServerUpdatedEvent delegate;

    PersistentServerUpdatedEventImpl(build.buf.gen.simplecloud.controller.v2.PersistentServerUpdatedEvent delegate) {
        this.delegate = delegate;
    }

    @Override
    public String getNetworkId() {
        return delegate.getNetworkId();
    }

    @Override
    public String getPersistentServerId() {
        return delegate.getPersistentServerId();
    }

    @Override
    @Nullable public String getName() {
        if (delegate.hasConfig() && delegate.getConfig().hasBaseConfig()) {
            String name = delegate.getConfig().getBaseConfig().getName();
            return name.isEmpty() ? null : name;
        }
        return null;
    }

    @Override
    public String getTimestamp() {
        return Instant.ofEpochSecond(delegate.getTimestamp()).toString();
    }

    @Override
    @Nullable public PersistentServer getPersistentServer() {
        if (!delegate.hasConfig() || !delegate.getConfig().hasBaseConfig()) {
            return null;
        }
        return ServerEventModelMapper.mapPersistentServer(
                delegate.getPersistentServerId(), delegate.getConfig(), delegate.getTimestamp());
    }
}
