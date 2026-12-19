package app.simplecloud.api.internal.model;

import app.simplecloud.api.base.ServerBase;
import app.simplecloud.api.blueprint.Blueprint;
import app.simplecloud.api.group.Group;
import app.simplecloud.api.persistentserver.PersistentServer;
import app.simplecloud.api.server.Server;
import app.simplecloud.api.server.ServerState;
import org.jetbrains.annotations.Nullable;

import java.util.Map;

public final class ServerImpl implements Server {
    private final ServerDetails details;
    private final ServerMetrics metrics;
    private final @Nullable Group group;
    private final @Nullable PersistentServer persistentServer;

    public ServerImpl(
            ServerDetails details,
            ServerMetrics metrics,
            @Nullable Group group,
            @Nullable PersistentServer persistentServer
    ) {
        this.details = details;
        this.metrics = metrics;
        this.group = group;
        this.persistentServer = persistentServer;
    }

    @Override
    public String getServerId() {
        return required(details.serverId(), "Server ID");
    }

    @Override
    @Nullable
    public String getPersistentServerId() {
        return details.persistentServerId();
    }

    @Override
    public int getNumericalId() {
        return required(details.numericalId(), "Numerical ID");
    }

    @Override
    @Nullable
    public String getServerGroupId() {
        return details.serverGroupId();
    }

    public @Nullable String getServerhostIdOrNull() {
        return details.serverhostId();
    }

    @Override
    public String getServerhostId() {
        return required(details.serverhostId(), "Serverhost ID");
    }

    @Override
    public String getNetworkId() {
        return required(details.networkId(), "Network ID");
    }

    @Override
    @Nullable
    public String getIp() {
        return details.ip();
    }

    @Override
    @Nullable
    public Integer getPort() {
        return details.port();
    }

    @Override
    public Integer getMinMemory() {
        return required(details.minMemory(), "Min memory");
    }

    @Override
    public Integer getMaxMemory() {
        return required(details.maxMemory(), "Max memory");
    }

    @Override
    @Nullable
    public Double getCpuUsage() {
        return metrics.cpuUsage();
    }

    @Override
    @Nullable
    public Double getMemoryUsage() {
        return metrics.memoryUsage();
    }

    @Override
    @Nullable
    public Integer getPlayerCount() {
        return metrics.playerCount();
    }

    @Override
    public Integer getMaxPlayers() {
        return required(details.maxPlayers(), "Max players");
    }

    @Override
    public ServerState getState() {
        return required(details.state(), "Server state");
    }

    @Override
    public String getCreatedAt() {
        return required(details.createdAt(), "Created at timestamp");
    }

    @Override
    public String getUpdatedAt() {
        return required(details.updatedAt(), "Updated at timestamp");
    }

    @Override
    @Nullable
    public String getLastActivity() {
        return metrics.lastActivity();
    }

    @Override
    @Nullable
    public Map<String, Object> getProperties() {
        return details.properties();
    }

    @Override
    @Nullable
    public Blueprint getBlueprint() {
        return null;
    }

    @Override
    public ServerBase getServerBase() {
        ServerBase base = getServerBaseOrNull();
        if (base == null) {
            throw new IllegalStateException("Server has no base configuration (neither group nor persistent server)");
        }
        return base;
    }

    public @Nullable ServerBase getServerBaseOrNull() {
        return group != null ? group : persistentServer;
    }

    @Override
    @Nullable
    public Group getGroup() {
        return group;
    }

    @Override
    @Nullable
    public PersistentServer getPersistentServer() {
        return persistentServer;
    }

    private static <T> T required(@Nullable T value, String name) {
        if (value == null) {
            throw new IllegalStateException(name + " is null");
        }
        return value;
    }
}
