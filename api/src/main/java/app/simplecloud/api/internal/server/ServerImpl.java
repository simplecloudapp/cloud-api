package app.simplecloud.api.internal.server;

import app.simplecloud.api.base.ServerBase;
import app.simplecloud.api.blueprint.Blueprint;
import app.simplecloud.api.group.Group;
import app.simplecloud.api.internal.ProtoEnumMapper;
import app.simplecloud.api.internal.config.EventConfigMapper;
import app.simplecloud.api.internal.config.StateColumnMapper;
import app.simplecloud.api.internal.group.GroupImpl;
import app.simplecloud.api.internal.persistentserver.PersistentServerImpl;
import app.simplecloud.api.internal.web.CollectionCopies;
import app.simplecloud.api.persistentserver.PersistentServer;
import app.simplecloud.api.server.Server;
import app.simplecloud.api.server.ServerState;
import app.simplecloud.api.web.models.ModelsPersistentServerInfo;
import app.simplecloud.api.web.models.ModelsServerGroupInfo;
import app.simplecloud.api.web.models.ModelsServerSummary;
import build.buf.gen.simplecloud.controller.v2.BaseServerConfig;
import build.buf.gen.simplecloud.controller.v2.ServerRuntimeInfo;
import build.buf.gen.simplecloud.controller.v2.StateServer;
import build.buf.gen.simplecloud.controller.v2.StateServerMetrics;
import org.jetbrains.annotations.Nullable;

import java.math.BigDecimal;
import java.util.Map;

public class ServerImpl implements Server {
    private final String serverId;
    private final String networkId;
    private final String serverGroupId;
    private final String persistentServerId;
    private final String serverhostId;
    private final Integer numericalId;
    private final String ip;
    private final Integer port;
    private final Integer minMemory;
    private final Integer maxMemory;
    private final Integer maxPlayers;
    private final Integer playerCount;
    private final Double cpuUsage;
    private final Double memoryUsage;
    private final ServerState state;
    private final Map<String, Object> properties;
    private final Group group;
    private final PersistentServer persistentServer;
    private final String createdAt;
    private final String updatedAt;
    private final String lastActivity;

    public ServerImpl(ModelsServerSummary summary) {
        this.serverId = summary.getServerId();
        this.networkId = summary.getNetworkId();
        this.serverGroupId = summary.getServerGroupId();
        this.persistentServerId = summary.getPersistentServerId();
        this.serverhostId = summary.getServerhostId();
        this.numericalId = summary.getNumericalId();
        this.ip = summary.getIp();
        this.port = summary.getPort();
        this.minMemory = summary.getMinMemory();
        this.maxMemory = summary.getMaxMemory();
        this.maxPlayers = summary.getMaxPlayers();
        this.playerCount = summary.getPlayerCount();
        this.cpuUsage = toDouble(summary.getCpuUsage());
        this.memoryUsage = toDouble(summary.getMemoryUsage());
        this.state = mapState(summary.getState());
        this.properties = CollectionCopies.copyMap(summary.getProperties());
        this.group = mapGroup(summary.getServerGroup());
        this.persistentServer = mapPersistentServer(summary.getPersistentServer());
        this.createdAt = summary.getCreatedAt();
        this.updatedAt = summary.getUpdatedAt();
        this.lastActivity = summary.getLastActivity();
    }

    /**
     * Creates the server carried by a server event. Events do not say when the server was created,
     * so both timestamps are the event time.
     */
    public ServerImpl(
            String networkId,
            String serverId,
            String serverGroupId,
            String persistentServerId,
            @Nullable BaseServerConfig config,
            @Nullable ServerRuntimeInfo runtimeInfo,
            @Nullable build.buf.gen.simplecloud.controller.v2.ServerState state,
            @Nullable Group group,
            @Nullable PersistentServer persistentServer,
            String eventTime
    ) {
        this.networkId = networkId;
        this.serverId = serverId;
        this.serverGroupId = blankToNull(serverGroupId);
        this.persistentServerId = blankToNull(persistentServerId);

        if (config != null) {
            this.minMemory = config.getMinMemory();
            this.maxMemory = config.getMaxMemory();
            this.maxPlayers = EventConfigMapper.selectMaxPlayers(config, runtimeInfo);
            this.properties = CollectionCopies.copyMap(EventConfigMapper.mapProperties(config));
        } else {
            this.minMemory = null;
            this.maxMemory = null;
            this.maxPlayers = null;
            this.properties = Map.of();
        }

        if (runtimeInfo != null) {
            this.numericalId = runtimeInfo.getNumericalId();
            this.ip = runtimeInfo.getIp();
            this.port = runtimeInfo.getPort();
            this.serverhostId = blankToNull(runtimeInfo.getServerhostId());
            this.playerCount = runtimeInfo.getPlayerCount();
        } else {
            this.numericalId = null;
            this.ip = null;
            this.port = null;
            this.serverhostId = null;
            this.playerCount = 0;
        }

        this.cpuUsage = null;
        this.memoryUsage = null;
        this.lastActivity = null;
        this.state = selectState(state, runtimeInfo);
        this.group = group;
        this.persistentServer = persistentServer;
        this.createdAt = eventTime;
        this.updatedAt = eventTime;
    }

    /** Creates the server from its row in the network copy. */
    public ServerImpl(
            String networkId,
            StateServer row,
            StateServerMetrics metrics,
            @Nullable Group group,
            @Nullable PersistentServer persistentServer
    ) {
        this.networkId = networkId;
        this.serverId = StateColumnMapper.mapId(row.getId());
        this.serverGroupId = StateColumnMapper.mapId(row.getServerGroupId());
        this.persistentServerId = StateColumnMapper.mapId(row.getPersistentServerId());
        this.serverhostId = StateColumnMapper.mapId(row.getServerhostId());
        this.numericalId = row.getNumericalId();
        this.ip = row.hasIp() ? row.getIp() : null;
        this.port = row.hasPort() ? Math.toIntExact(row.getPort()) : null;
        this.minMemory = Math.toIntExact(row.getMinMemory());
        this.maxMemory = Math.toIntExact(row.getMaxMemory());
        this.maxPlayers = Math.toIntExact(row.getMaxPlayers());
        this.state = StateColumnMapper.mapServerState(row.getState());
        this.properties = CollectionCopies.copyMap(StateColumnMapper.mapProperties(row.getPropertiesJson()));
        this.group = group;
        this.persistentServer = persistentServer;
        this.createdAt = StateColumnMapper.formatEpochMicros(row.getCreatedAtMicros());
        this.updatedAt = StateColumnMapper.formatEpochMicros(row.getUpdatedAtMicros());
        this.playerCount = metrics.getPlayerCount();
        this.cpuUsage = metrics.getCpuUsage();
        this.memoryUsage = metrics.getMemoryUsage();
        // As in the controller's responses.
        this.lastActivity = metrics.hasLastActivityNanos()
                ? StateColumnMapper.formatEpochNanos(metrics.getLastActivityNanos())
                : "";
    }

    @Override
    public String getServerId() {
        if (serverId == null) {
            throw new IllegalStateException("Server ID is null");
        }
        return serverId;
    }

    @Override
    @Nullable
    public String getPersistentServerId() {
        return persistentServerId;
    }

    @Override
    public int getNumericalId() {
        if (numericalId == null) {
            throw new IllegalStateException("Numerical ID is null");
        }
        return numericalId;
    }

    @Override
    @Nullable
    public String getServerGroupId() {
        return serverGroupId;
    }

    @Override
    public String getServerhostId() {
        if (serverhostId == null) {
            throw new IllegalStateException("Serverhost ID is null");
        }
        return serverhostId;
    }

    @Nullable String getServerhostIdOrNull() {
        return serverhostId;
    }

    @Override
    public String getNetworkId() {
        if (networkId == null) {
            throw new IllegalStateException("Network ID is null");
        }
        return networkId;
    }

    @Override
    @Nullable
    public String getIp() {
        return ip;
    }

    @Override
    @Nullable
    public Integer getPort() {
        return port;
    }

    @Override
    public Integer getMinMemory() {
        if (minMemory == null) {
            throw new IllegalStateException("Min memory is null");
        }
        return minMemory;
    }

    @Override
    public Integer getMaxMemory() {
        if (maxMemory == null) {
            throw new IllegalStateException("Max memory is null");
        }
        return maxMemory;
    }

    @Override
    @Nullable
    public Double getCpuUsage() {
        return cpuUsage;
    }

    @Override
    @Nullable
    public Double getMemoryUsage() {
        return memoryUsage;
    }

    @Override
    @Nullable
    public Integer getPlayerCount() {
        return playerCount;
    }

    @Override
    public Integer getMaxPlayers() {
        if (maxPlayers == null) {
            throw new IllegalStateException("Max players is null");
        }
        return maxPlayers;
    }

    @Override
    public ServerState getState() {
        if (state == null) {
            throw new IllegalStateException("Server state is null");
        }
        return state;
    }

    @Override
    public String getCreatedAt() {
        if (createdAt == null) {
            throw new IllegalStateException("Created at timestamp is null");
        }
        return createdAt;
    }

    @Override
    public String getUpdatedAt() {
        if (updatedAt == null) {
            throw new IllegalStateException("Updated at timestamp is null");
        }
        return updatedAt;
    }

    @Override
    @Nullable
    public String getLastActivity() {
        return lastActivity;
    }

    @Override
    @Nullable
    public Map<String, Object> getProperties() {
        return properties;
    }

    @Override
    @Nullable
    public Blueprint getBlueprint() {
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
    @Nullable
    public Group getGroup() {
        return group;
    }

    @Override
    @Nullable
    public PersistentServer getPersistentServer() {
        return persistentServer;
    }

    @Nullable
    private static Double toDouble(@Nullable BigDecimal value) {
        return value != null ? value.doubleValue() : null;
    }

    @Nullable
    private static ServerState mapState(@Nullable ModelsServerSummary.StateEnum state) {
        return state != null ? ServerState.parse(state) : null;
    }

    @Nullable
    private static Group mapGroup(@Nullable ModelsServerGroupInfo info) {
        return info != null ? new GroupImpl(info) : null;
    }

    @Nullable
    private static PersistentServer mapPersistentServer(@Nullable ModelsPersistentServerInfo info) {
        return info != null ? new PersistentServerImpl(info) : null;
    }

    @Nullable
    private static ServerState selectState(
            @Nullable build.buf.gen.simplecloud.controller.v2.ServerState eventState,
            @Nullable ServerRuntimeInfo runtimeInfo
    ) {
        if (eventState != null) {
            return ProtoEnumMapper.mapServerState(eventState);
        }
        if (runtimeInfo != null) {
            return ProtoEnumMapper.mapServerState(runtimeInfo.getState());
        }
        return null;
    }

    @Nullable
    private static String blankToNull(@Nullable String value) {
        return value == null || value.isBlank() ? null : value;
    }
}
