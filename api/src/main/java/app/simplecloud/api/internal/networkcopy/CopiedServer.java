package app.simplecloud.api.internal.networkcopy;

import app.simplecloud.api.base.ServerBase;
import app.simplecloud.api.blueprint.Blueprint;
import app.simplecloud.api.group.Group;
import app.simplecloud.api.persistentserver.PersistentServer;
import app.simplecloud.api.server.Server;
import app.simplecloud.api.server.ServerState;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.Optional;

/**
 * A server of the network copy. It answers like a server read over HTTP, except that {@link #getGroup()} and
 * {@link #getPersistentServer()} return the complete group or persistent server of the copy.
 */
public final class CopiedServer implements Server {

    private final ServerItem item;
    private final String networkId;
    private final @Nullable ServerMetrics metrics;
    private final @Nullable CopiedGroup group;
    private final @Nullable CopiedPersistentServer persistentServer;

    CopiedServer(
            ServerItem item,
            String networkId,
            @Nullable ServerMetrics metrics,
            @Nullable CopiedGroup group,
            @Nullable CopiedPersistentServer persistentServer
    ) {
        this.item = item;
        this.networkId = networkId;
        this.metrics = metrics;
        this.group = group;
        this.persistentServer = persistentServer;
    }

    /**
     * The creation time in microseconds since the epoch, for sorting.
     */
    public long createdAtMicros() {
        return item.createdAtMicros();
    }

    /**
     * The update time in microseconds since the epoch, for sorting.
     */
    public long updatedAtMicros() {
        return item.updatedAtMicros();
    }

    /**
     * The serverhost id, for filters. {@link #getServerhostId()} throws without one, as over HTTP.
     */
    public Optional<String> findServerhostId() {
        return Optional.ofNullable(item.serverhostId());
    }

    @Override
    public String getServerId() {
        return item.id();
    }

    @Override
    public @Nullable String getPersistentServerId() {
        return item.persistentServerId();
    }

    @Override
    public int getNumericalId() {
        return item.numericalId();
    }

    @Override
    public @Nullable String getServerGroupId() {
        return item.serverGroupId();
    }

    @Override
    public String getServerhostId() {
        if (item.serverhostId() == null) {
            throw new IllegalStateException("Serverhost ID is null");
        }
        return item.serverhostId();
    }

    @Override
    public String getNetworkId() {
        return networkId;
    }

    @Override
    public @Nullable String getIp() {
        return item.ip();
    }

    @Override
    public @Nullable Integer getPort() {
        return item.port();
    }

    @Override
    public Integer getMinMemory() {
        return item.minMemory();
    }

    @Override
    public Integer getMaxMemory() {
        return item.maxMemory();
    }

    @Override
    public Double getCpuUsage() {
        return metrics == null ? 0.0 : metrics.cpuUsage();
    }

    @Override
    public Double getMemoryUsage() {
        return metrics == null ? 0.0 : metrics.memoryUsage();
    }

    @Override
    public Integer getPlayerCount() {
        return metrics == null ? 0 : metrics.playerCount();
    }

    @Override
    public Integer getMaxPlayers() {
        return item.maxPlayers();
    }

    @Override
    public ServerState getState() {
        return item.state();
    }

    @Override
    public String getCreatedAt() {
        return item.createdAt();
    }

    @Override
    public String getUpdatedAt() {
        return item.updatedAt();
    }

    @Override
    public String getLastActivity() {
        return metrics == null ? "" : metrics.lastActivity();
    }

    @Override
    public @Nullable Map<String, Object> getProperties() {
        return item.properties();
    }

    @Override
    public @Nullable Blueprint getBlueprint() {
        return null;
    }

    @Override
    public ServerBase getServerBase() {
        if (group != null) {
            return group;
        }
        if (persistentServer != null) {
            return persistentServer;
        }
        throw new IllegalStateException("Server has no base configuration (neither group nor persistent server)");
    }

    @Override
    public @Nullable Group getGroup() {
        return group;
    }

    @Override
    public @Nullable PersistentServer getPersistentServer() {
        return persistentServer;
    }
}
