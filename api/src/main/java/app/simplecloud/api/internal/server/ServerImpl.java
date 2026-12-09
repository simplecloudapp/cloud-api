package app.simplecloud.api.internal.server;

import app.simplecloud.api.base.ServerBase;
import app.simplecloud.api.blueprint.Blueprint;
import app.simplecloud.api.group.Group;
import app.simplecloud.api.internal.blueprint.BlueprintImpl;
import app.simplecloud.api.internal.group.GroupImpl;
import app.simplecloud.api.internal.persistentserver.PersistentServerImpl;
import app.simplecloud.api.internal.util.ProtoConversionUtil;
import app.simplecloud.api.persistentserver.PersistentServer;
import app.simplecloud.api.server.Server;
import app.simplecloud.api.server.ServerState;
import app.simplecloud.api.web.models.ModelsBlueprintInfo;
import app.simplecloud.api.web.models.ModelsServerGroupInfo;
import app.simplecloud.api.web.models.ModelsServerSummary;
import app.simplecloud.api.web.models.ModelsSourceInfo;
import org.jetbrains.annotations.Nullable;

import java.math.BigDecimal;
import java.util.Map;

public final class ServerImpl implements Server {
    private final ModelsServerSummary delegate;
    private volatile @Nullable Blueprint blueprint;
    private volatile @Nullable Group group;
    private volatile @Nullable PersistentServer persistentServer;

    public ServerImpl(ModelsServerSummary delegate) {
        this.delegate = delegate;
    }

    public void setBlueprint(@Nullable Blueprint blueprint) {
        this.blueprint = blueprint;
    }

    public void setGroup(Group group) {
        this.group = group;
    }

    public void setPersistentServer(PersistentServer persistentServer) {
        this.persistentServer = persistentServer;
    }

    @Override
    public String getServerId() {
        String serverId = delegate.getServerId();
        if (serverId == null) {
            throw new IllegalStateException("Server ID is null");
        }
        return serverId;
    }

    @Override
    public @Nullable String getPersistentServerId() {
        return delegate.getPersistentServerId();
    }

    @Override
    public int getNumericalId() {
        Integer numericalId = delegate.getNumericalId();
        if (numericalId == null) {
            throw new IllegalStateException("Numerical ID is null");
        }
        return numericalId;
    }

    @Override
    public @Nullable String getServerGroupId() {
        return delegate.getServerGroupId();
    }

    @Override
    public @Nullable String getServerhostId() {
        return delegate.getServerhostId();
    }

    @Override
    public String getNetworkId() {
        String networkId = delegate.getNetworkId();
        if (networkId == null) {
            throw new IllegalStateException("Network ID is null");
        }
        return networkId;
    }

    @Override
    public @Nullable String getIp() {
        return delegate.getIp();
    }

    @Override
    public @Nullable Integer getPort() {
        return delegate.getPort();
    }

    @Override
    public Integer getMinMemory() {
        Integer minMemory = delegate.getMinMemory();
        return minMemory != null ? minMemory : 0;
    }

    @Override
    public Integer getMaxMemory() {
        Integer maxMemory = delegate.getMaxMemory();
        return maxMemory != null ? maxMemory : 0;
    }

    @Override
    public @Nullable Double getCpuUsage() {
        BigDecimal cpuUsage = delegate.getCpuUsage();
        return cpuUsage != null ? cpuUsage.doubleValue() : null;
    }

    @Override
    public @Nullable Double getMemoryUsage() {
        BigDecimal memoryUsage = delegate.getMemoryUsage();
        return memoryUsage != null ? memoryUsage.doubleValue() : null;
    }

    @Override
    public @Nullable Double getHeapUsage() {
        BigDecimal heapUsage = delegate.getHeapUsage();
        return heapUsage != null ? heapUsage.doubleValue() : null;
    }

    @Override
    public Integer getPlayerCount() {
        Integer playerCount = delegate.getPlayerCount();
        return playerCount != null ? playerCount : 0;
    }

    @Override
    public Integer getMaxPlayers() {
        Integer maxPlayers = delegate.getMaxPlayers();
        return maxPlayers != null ? maxPlayers : 0;
    }

    @Override
    public ServerState getState() {
        return ProtoConversionUtil.convertServerState(delegate.getState());
    }

    @Override
    public String getCreatedAt() {
        String createdAt = delegate.getCreatedAt();
        if (createdAt == null) {
            throw new IllegalStateException("Created at timestamp is null");
        }
        return createdAt;
    }

    @Override
    public String getUpdatedAt() {
        String updatedAt = delegate.getUpdatedAt();
        if (updatedAt == null) {
            throw new IllegalStateException("Updated at timestamp is null");
        }
        return updatedAt;
    }

    @Override
    public @Nullable String getLastActivity() {
        String lastActivity = delegate.getLastActivity();
        return lastActivity == null || lastActivity.isBlank() ? null : lastActivity;
    }

    @Override
    public @Nullable Map<String, Object> getProperties() {
        return delegate.getProperties();
    }

    @Override
    public @Nullable Blueprint getBlueprint() {
        if (blueprint == null) {
            ModelsServerGroupInfo serverGroup = delegate.getServerGroup();
            ModelsSourceInfo source = serverGroup != null ? serverGroup.getSource() : null;
            ModelsBlueprintInfo info = source != null ? source.getBlueprint() : null;
            if (info != null && info.getId() != null) {
                blueprint = BlueprintImpl.from(info);
            }
        }
        return blueprint;
    }

    @Override
    public ServerBase getServerBase() {
        if (group != null) {
            return group;
        }
        if (persistentServer != null) {
            return persistentServer;
        }
        Group g = getGroup();
        if (g != null) {
            return g;
        }
        PersistentServer ps = getPersistentServer();
        if (ps != null) {
            return ps;
        }
        throw new IllegalStateException("Server has no base configuration (neither group nor persistent server)");
    }

    @Override
    public @Nullable Group getGroup() {
        if (group == null && delegate.getServerGroup() != null) {
            group = GroupImpl.from(delegate.getServerGroup());
        }
        return group;
    }

    @Override
    public @Nullable PersistentServer getPersistentServer() {
        if (persistentServer == null && delegate.getPersistentServer() != null) {
            persistentServer = PersistentServerImpl.from(delegate.getPersistentServer(), getPlayerCount());
        }

        return persistentServer;
    }
}
