package app.simplecloud.api.internal.persistentserver;

import app.simplecloud.api.group.GroupServerType;
import app.simplecloud.api.group.SourceConfig;
import app.simplecloud.api.group.WorkflowsConfig;
import app.simplecloud.api.internal.ProtoEnumMapper;
import app.simplecloud.api.internal.config.EventConfigMapper;
import app.simplecloud.api.internal.config.ResponseConfigMapper;
import app.simplecloud.api.internal.config.StateColumnMapper;
import app.simplecloud.api.internal.web.CollectionCopies;
import app.simplecloud.api.persistentserver.PersistentServer;
import app.simplecloud.api.web.models.ModelsPersistentServerInfo;
import app.simplecloud.api.web.models.ModelsPersistentServerSummary;
import build.buf.gen.simplecloud.controller.v2.BaseServerConfig;
import build.buf.gen.simplecloud.controller.v2.PersistentServerConfig;
import build.buf.gen.simplecloud.controller.v2.ServerRuntimeInfo;
import build.buf.gen.simplecloud.controller.v2.StatePersistentServer;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

public class PersistentServerImpl implements PersistentServer {
    private final String persistentServerId;
    private final String name;
    private final String type;
    private final Integer minMemory;
    private final Integer maxMemory;
    private final Integer maxPlayers;
    private final int playerCount;
    private final Boolean active;
    private final Integer priority;
    private final String serverhostId;
    // Callers may edit a config, so each of them gets a new one.
    private final Supplier<@Nullable SourceConfig> source;
    private final Supplier<@Nullable WorkflowsConfig> workflows;
    private final Map<String, Object> properties;
    private final List<String> tags;
    private final String createdAt;
    private final String updatedAt;

    public PersistentServerImpl(ModelsPersistentServerSummary summary) {
        Integer reportedPlayerCount = summary.getPlayerCount();
        this.persistentServerId = summary.getPersistentServerId();
        this.name = summary.getName();
        this.type = summary.getType();
        this.minMemory = summary.getMinMemory();
        this.maxMemory = summary.getMaxMemory();
        this.maxPlayers = summary.getMaxPlayers();
        this.playerCount = reportedPlayerCount != null ? Math.max(reportedPlayerCount, 0) : 0;
        this.active = summary.getActive();
        this.priority = summary.getPriority();
        this.serverhostId = summary.getServerhostId();
        this.source = () -> ResponseConfigMapper.mapSource(summary.getSource());
        this.workflows = () -> ResponseConfigMapper.mapWorkflows(summary.getWorkflows());
        this.properties = CollectionCopies.copyMap(summary.getProperties());
        this.tags = CollectionCopies.copyList(summary.getTags());
        this.createdAt = summary.getCreatedAt();
        this.updatedAt = summary.getUpdatedAt();
    }

    /**
     * Creates the persistent server embedded in a server response, which has no priority or player
     * count.
     */
    public PersistentServerImpl(ModelsPersistentServerInfo info) {
        this.persistentServerId = info.getId();
        this.name = info.getName();
        this.type = info.getType();
        this.minMemory = info.getMinMemory();
        this.maxMemory = info.getMaxMemory();
        this.maxPlayers = info.getMaxPlayers();
        this.playerCount = 0;
        this.active = info.getActive();
        this.priority = null;
        this.serverhostId = info.getServerhostId();
        this.source = () -> ResponseConfigMapper.mapSource(info.getSource());
        this.workflows = () -> ResponseConfigMapper.mapWorkflows(info.getWorkflows());
        this.properties = CollectionCopies.copyMap(info.getProperties());
        this.tags = CollectionCopies.copyList(info.getTags());
        this.createdAt = info.getCreatedAt();
        this.updatedAt = info.getUpdatedAt();
    }

    /**
     * Creates the persistent server carried by a server event. Priority and player count stay
     * empty, as for a persistent server embedded in a server response, although the event has them.
     */
    public PersistentServerImpl(
            String persistentServerId,
            PersistentServerConfig config,
            @Nullable ServerRuntimeInfo runtimeInfo,
            String eventTime
    ) {
        BaseServerConfig base = config.getBaseConfig();
        this.persistentServerId = persistentServerId;
        this.name = base.getName();
        this.type = ProtoEnumMapper.mapServerTypeName(base.getType());
        this.minMemory = base.getMinMemory();
        this.maxMemory = base.getMaxMemory();
        this.maxPlayers = EventConfigMapper.selectMaxPlayers(base, runtimeInfo);
        this.playerCount = 0;
        this.active = base.getActive();
        this.priority = null;
        this.serverhostId = selectServerhostId(config, runtimeInfo);
        this.source = () -> EventConfigMapper.mapSource(base);
        this.workflows = () -> mapWorkflowsOrNull(base);
        this.properties = CollectionCopies.copyMap(EventConfigMapper.mapProperties(base));
        this.tags = List.copyOf(base.getTagsList());
        this.createdAt = eventTime;
        this.updatedAt = eventTime;
    }

    /** Creates the persistent server from its row in the network copy. */
    public PersistentServerImpl(StatePersistentServer row, int playerCount) {
        this.persistentServerId = StateColumnMapper.mapId(row.getId());
        this.name = row.getName();
        this.type = StateColumnMapper.requireKnownType(row.getType());
        this.minMemory = row.getMinMemory();
        this.maxMemory = row.getMaxMemory();
        this.maxPlayers = row.getMaxPlayers();
        this.playerCount = playerCount;
        this.active = row.getActive();
        this.priority = row.getPriority();
        this.serverhostId = StateColumnMapper.mapId(row.getServerhostId());
        this.source = () -> mapSource(row);
        this.workflows = () -> StateColumnMapper.mapWorkflows(row.getWorkflowsJson());
        this.properties = CollectionCopies.copyMap(StateColumnMapper.mapProperties(row.getPropertiesJson()));
        this.tags = List.copyOf(row.getTagsList());
        this.createdAt = StateColumnMapper.formatEpochMicros(row.getCreatedAtMicros());
        this.updatedAt = StateColumnMapper.formatEpochMicros(row.getUpdatedAtMicros());
    }

    @Override
    public String getPersistentServerId() {
        if (persistentServerId == null) {
            throw new IllegalStateException("Persistent server ID is null");
        }
        return persistentServerId;
    }

    @Override
    @Nullable
    public Boolean isActive() {
        return active;
    }

    @Override
    @Nullable
    public Integer getPriority() {
        return priority;
    }

    @Override
    public int getPlayerCount() {
        return playerCount;
    }

    @Override
    @Nullable
    public String getServerhostId() {
        return serverhostId;
    }

    @Override
    public String getName() {
        if (name == null) {
            throw new IllegalStateException("Persistent server name is null");
        }
        return name;
    }

    @Override
    @Nullable
    public Integer getMinMemory() {
        return minMemory;
    }

    @Override
    @Nullable
    public Integer getMaxMemory() {
        return maxMemory;
    }

    @Override
    @Nullable
    public Integer getMaxPlayers() {
        return maxPlayers;
    }

    @Override
    @Nullable
    public SourceConfig getSource() {
        return source.get();
    }

    @Override
    @Nullable
    public WorkflowsConfig getWorkflows() {
        return workflows.get();
    }

    @Override
    @Nullable
    public Map<String, Object> getProperties() {
        return properties;
    }

    @Override
    @Nullable
    public List<String> getTags() {
        return tags;
    }

    @Override
    public GroupServerType getType() {
        if (type == null) {
            throw new IllegalStateException("Persistent server type is null");
        }
        try {
            return GroupServerType.valueOf(type);
        } catch (IllegalArgumentException e) {
            throw new IllegalStateException("Invalid persistent server type: " + type, e);
        }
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

    private static @Nullable SourceConfig mapSource(StatePersistentServer row) {
        String image = row.hasImage() ? row.getImage() : null;
        return StateColumnMapper.mapSource(row.getSourceType(), row.getBlueprintId(), image);
    }

    @Nullable
    private static String selectServerhostId(
            PersistentServerConfig config,
            @Nullable ServerRuntimeInfo runtimeInfo
    ) {
        if (!config.getDeploymentHost().isBlank()) {
            return config.getDeploymentHost();
        }
        if (runtimeInfo != null && !runtimeInfo.getServerhostId().isBlank()) {
            return runtimeInfo.getServerhostId();
        }
        return null;
    }

    @Nullable
    private static WorkflowsConfig mapWorkflowsOrNull(BaseServerConfig config) {
        if (config.getWorkflows().getManualCount() == 0 && !config.getWorkflows().hasWhen()) {
            return null;
        }
        return EventConfigMapper.mapWorkflows(config);
    }
}
