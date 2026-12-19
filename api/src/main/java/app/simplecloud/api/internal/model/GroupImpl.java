package app.simplecloud.api.internal.model;

import app.simplecloud.api.group.DeploymentConfig;
import app.simplecloud.api.group.Group;
import app.simplecloud.api.group.GroupServerType;
import app.simplecloud.api.group.ScalingConfig;
import app.simplecloud.api.group.SourceConfig;
import app.simplecloud.api.group.WorkflowsConfig;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Map;

import static app.simplecloud.api.internal.model.ServerSettings.require;

public final class GroupImpl implements Group {
    private final String id;
    private final ServerSettings settings;

    public GroupImpl(String id, ServerSettings settings) {
        this.id = id;
        this.settings = settings;
    }

    @Override
    public String getServerGroupId() {
        return require(id, "Server group ID");
    }

    @Override
    public String getName() {
        return require(settings.name(), "Group name");
    }

    @Override
    public GroupServerType getType() {
        return settings.requireType("Group");
    }

    @Override
    public @Nullable Integer getMinMemory() {
        return settings.minMemory();
    }

    @Override
    public @Nullable Integer getMaxMemory() {
        return settings.maxMemory();
    }

    @Override
    public @Nullable Integer getMaxPlayers() {
        return settings.maxPlayers();
    }

    @Override
    public @Nullable Boolean isActive() {
        return settings.active();
    }

    @Override
    public @Nullable Integer getPriority() {
        return settings.priority();
    }

    @Override
    public @Nullable List<String> getTags() {
        return settings.tags();
    }

    @Override
    public @Nullable Map<String, Object> getProperties() {
        return settings.properties();
    }

    @Override
    public @Nullable DeploymentConfig getDeployment() {
        return settings.configs().getDeployment();
    }

    @Override
    public @Nullable ScalingConfig getScaling() {
        return settings.configs().getScaling();
    }

    @Override
    public @Nullable SourceConfig getSource() {
        return settings.configs().getSource();
    }

    @Override
    public @Nullable WorkflowsConfig getWorkflows() {
        return settings.configs().getWorkflows();
    }

    @Override
    public String getCreatedAt() {
        return require(settings.createdAt(), "Created at timestamp");
    }

    @Override
    public String getUpdatedAt() {
        return require(settings.updatedAt(), "Updated at timestamp");
    }
}
