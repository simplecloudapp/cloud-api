package app.simplecloud.api.internal.group;

import app.simplecloud.api.group.DeploymentConfig;
import app.simplecloud.api.group.Group;
import app.simplecloud.api.group.GroupServerType;
import app.simplecloud.api.group.ScalingConfig;
import app.simplecloud.api.group.SourceConfig;
import app.simplecloud.api.group.WorkflowsConfig;
import app.simplecloud.api.internal.ProtoConversionUtil;
import app.simplecloud.api.internal.ValueOrFailure;
import app.simplecloud.api.internal.config.ConfigEventMapper;
import app.simplecloud.api.internal.config.ConfigResponseMapper;
import app.simplecloud.api.web.models.ModelsServerGroupInfo;
import app.simplecloud.api.web.models.ModelsServerGroupSummary;
import build.buf.gen.simplecloud.controller.v2.BaseServerConfig;
import build.buf.gen.simplecloud.controller.v2.ServerGroupConfig;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

public class GroupImpl implements Group {
    private final String serverGroupId;
    private final String name;
    private final String type;
    private final Integer minMemory;
    private final Integer maxMemory;
    private final Integer maxPlayers;
    private final Boolean active;
    private final Integer priority;
    // An invalid config must not hide the group, or the server that carries it. Only reading that config fails.
    private final ValueOrFailure<DeploymentConfig> deployment;
    private final ValueOrFailure<ScalingConfig> scaling;
    private final ValueOrFailure<SourceConfig> source;
    private final ValueOrFailure<WorkflowsConfig> workflows;
    private final Map<String, Object> properties;
    private final List<String> tags;
    private final String createdAt;
    private final String updatedAt;

    public GroupImpl(ModelsServerGroupSummary summary) {
        this.serverGroupId = summary.getServerGroupId();
        this.name = summary.getName();
        this.type = summary.getType();
        this.minMemory = summary.getMinMemory();
        this.maxMemory = summary.getMaxMemory();
        this.maxPlayers = summary.getMaxPlayers();
        this.active = summary.getActive();
        this.priority = summary.getPriority();
        this.deployment = ValueOrFailure.of(() -> ConfigResponseMapper.mapDeployment(summary.getDeployment()));
        this.scaling = ValueOrFailure.of(() -> ConfigResponseMapper.mapScaling(summary.getScaling()));
        this.source = ValueOrFailure.of(() -> ConfigResponseMapper.mapSource(summary.getSource()));
        this.workflows = ValueOrFailure.of(() -> ConfigResponseMapper.mapWorkflows(summary.getWorkflows()));
        this.properties = summary.getProperties();
        this.tags = summary.getTags();
        this.createdAt = summary.getCreatedAt();
        this.updatedAt = summary.getUpdatedAt();
    }

    /**
     * Creates the group embedded in a server response, which has no memory, player limit, active
     * flag or priority.
     */
    public GroupImpl(ModelsServerGroupInfo info) {
        this.serverGroupId = info.getId();
        this.name = info.getName();
        this.type = info.getType();
        this.minMemory = null;
        this.maxMemory = null;
        this.maxPlayers = null;
        this.active = null;
        this.priority = null;
        this.deployment = ValueOrFailure.of(() -> ConfigResponseMapper.mapEmbeddedDeployment(info));
        this.scaling = ValueOrFailure.of(() -> ConfigResponseMapper.mapEmbeddedScaling(info));
        this.source = ValueOrFailure.of(() -> ConfigResponseMapper.mapEmbeddedSource(info));
        this.workflows = ValueOrFailure.of(() -> ConfigResponseMapper.mapEmbeddedWorkflows(info));
        this.properties = info.getProperties();
        this.tags = info.getTags();
        this.createdAt = info.getCreatedAt();
        this.updatedAt = info.getUpdatedAt();
    }

    /**
     * Creates the group carried by a server event. Memory, player limit, active flag and priority
     * stay null, as for a group embedded in a server response, although the event has them.
     */
    public GroupImpl(String serverGroupId, ServerGroupConfig config, String eventTime) {
        BaseServerConfig base = config.getBaseConfig();
        this.serverGroupId = serverGroupId;
        this.name = base.getName();
        this.type = ProtoConversionUtil.convertServerTypeToString(base.getType());
        this.minMemory = null;
        this.maxMemory = null;
        this.maxPlayers = null;
        this.active = null;
        this.priority = null;
        this.deployment = ValueOrFailure.of(() -> ConfigEventMapper.mapDeployment(config));
        this.scaling = ValueOrFailure.of(() -> ConfigEventMapper.mapScaling(config));
        this.source = ValueOrFailure.of(() -> ConfigEventMapper.mapSource(base));
        this.workflows = ValueOrFailure.of(() -> ConfigEventMapper.mapWorkflows(base));
        this.properties = ConfigEventMapper.mapProperties(base);
        this.tags = new ArrayList<>(base.getTagsList());
        this.createdAt = eventTime;
        this.updatedAt = eventTime;
    }

    @Override
    public String getServerGroupId() {
        if (serverGroupId == null) {
            throw new IllegalStateException("Server group ID is null");
        }
        return serverGroupId;
    }

    @Override
    public String getName() {
        if (name == null) {
            throw new IllegalStateException("Group name is null");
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
    public Boolean isActive() {
        return active;
    }

    @Override
    @Nullable
    public Integer getPriority() {
        return priority;
    }

    @Override
    @Nullable
    public DeploymentConfig getDeployment() {
        return deployment.getOrThrow();
    }

    @Override
    @Nullable
    public ScalingConfig getScaling() {
        return scaling.getOrThrow();
    }

    @Override
    @Nullable
    public SourceConfig getSource() {
        return source.getOrThrow();
    }

    @Override
    @Nullable
    public WorkflowsConfig getWorkflows() {
        return workflows.getOrThrow();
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
            throw new IllegalStateException("Group type is null");
        }
        try {
            return GroupServerType.valueOf(type);
        } catch (IllegalArgumentException e) {
            throw new IllegalStateException("Invalid group type: " + type, e);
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
}
