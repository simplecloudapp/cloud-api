package app.simplecloud.api.internal.event.persistentserver;

import app.simplecloud.api.event.persistentserver.PersistentServerStoppedEvent;
import app.simplecloud.api.internal.event.server.ServerEventModelMapper;
import app.simplecloud.api.persistentserver.PersistentServer;
import org.jetbrains.annotations.Nullable;

import java.time.Instant;

final class PersistentServerStoppedEventImpl implements PersistentServerStoppedEvent {
    private final build.buf.gen.simplecloud.controller.v2.PersistentServerStoppedEvent delegate;

    PersistentServerStoppedEventImpl(build.buf.gen.simplecloud.controller.v2.PersistentServerStoppedEvent delegate) {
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
    public @Nullable String getServerId() {
        String serverId = delegate.getServerId();
        return serverId.isEmpty() ? null : serverId;
    }

    @Override
    public String getTimestamp() {
        return Instant.ofEpochSecond(delegate.getTimestamp()).toString();
    }

    @Override
    public @Nullable PersistentServer getPersistentServer() {
        if (!delegate.hasConfig() || !delegate.getConfig().hasBaseConfig()) {
            return null;
        }
        return ServerEventModelMapper.mapPersistentServer(
                delegate.getPersistentServerId(), delegate.getConfig(), delegate.getTimestamp());
    }

    @Override
    public @Nullable String getReason() {
        String reason = delegate.getReason();
        return reason.isEmpty() ? null : reason;
    }

    @Override
    public boolean isCrashed() {
        return delegate.getCrashed();
    }

    @Override
    public @Nullable Integer getExitCode() {
        int exitCode = delegate.getExitCode();
        return exitCode != 0 ? exitCode : null;
    }
}
