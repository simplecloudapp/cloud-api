package app.simplecloud.api.internal.event.server;

import app.simplecloud.api.event.server.ServerStartedEvent;
import app.simplecloud.api.server.Server;
import org.jetbrains.annotations.Nullable;

import java.time.Instant;

final class ServerStartedEventImpl implements ServerStartedEvent {
    private final build.buf.gen.simplecloud.controller.v2.ServerStartedEvent delegate;
    private volatile @Nullable Server server;

    ServerStartedEventImpl(build.buf.gen.simplecloud.controller.v2.ServerStartedEvent delegate) {
        this.delegate = delegate;
    }

    @Override
    public String getNetworkId() {
        return delegate.getNetworkId();
    }

    @Override
    public String getServerId() {
        return delegate.getServerId();
    }

    @Override
    public @Nullable String getServerGroupId() {
        String serverGroupId = delegate.getServerGroupId();
        return serverGroupId.isEmpty() ? null : serverGroupId;
    }

    @Override
    public Server getServer() {
        if (server == null) {
            if (!delegate.hasConfig() && !delegate.hasGroupConfig() && !delegate.hasPersistentServerConfig()) {
                throw new IllegalStateException("Server data is not available in ServerStartedEvent");
            }
            server = ServerEventModelMapper.mapServer(
                    delegate.getNetworkId(),
                    delegate.getServerId(),
                    delegate.getServerGroupId(),
                    delegate.getPersistentServerId(),
                    delegate.hasConfig() ? delegate.getConfig() : null,
                    delegate.hasRuntimeInfo() ? delegate.getRuntimeInfo() : null,
                    delegate.getState(),
                    delegate.hasGroupConfig() ? delegate.getGroupConfig() : null,
                    delegate.hasPersistentServerConfig() ? delegate.getPersistentServerConfig() : null,
                    delegate.getTimestamp());
        }
        return server;
    }

    @Override
    public String getTimestamp() {
        return Instant.ofEpochSecond(delegate.getTimestamp()).toString();
    }
}
