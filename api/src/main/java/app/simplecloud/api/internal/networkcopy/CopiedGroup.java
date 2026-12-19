package app.simplecloud.api.internal.networkcopy;

import app.simplecloud.api.group.DeploymentConfig;
import app.simplecloud.api.group.Group;
import app.simplecloud.api.group.GroupServerType;
import app.simplecloud.api.group.ScalingConfig;
import app.simplecloud.api.group.SourceConfig;
import app.simplecloud.api.group.WorkflowsConfig;
import app.simplecloud.api.internal.ConfigCopies;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Map;

/**
 * A server group of the network copy. It answers like a group read over HTTP. Each configuration getter returns a
 * new copy, which the caller may change.
 */
public final class CopiedGroup implements Group {

    private final GroupItem item;

    CopiedGroup(GroupItem item) {
        this.item = item;
    }

    @Override
    public String getServerGroupId() {
        return item.id();
    }

    @Override
    public String getName() {
        return item.name();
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
    public Integer getMaxPlayers() {
        return item.maxPlayers();
    }

    @Override
    public Boolean isActive() {
        return item.active();
    }

    @Override
    public Integer getPriority() {
        return item.priority();
    }

    @Override
    public @Nullable DeploymentConfig getDeployment() {
        return ConfigCopies.copyOf(item.deployment());
    }

    @Override
    public @Nullable ScalingConfig getScaling() {
        return ConfigCopies.copyOf(item.scaling());
    }

    @Override
    public SourceConfig getSource() {
        return ConfigCopies.copyOf(item.source());
    }

    @Override
    public @Nullable WorkflowsConfig getWorkflows() {
        return ConfigCopies.copyOf(item.workflows());
    }

    @Override
    public @Nullable Map<String, Object> getProperties() {
        return item.properties();
    }

    @Override
    public List<String> getTags() {
        return item.tags();
    }

    @Override
    public GroupServerType getType() {
        return item.type();
    }

    @Override
    public String getCreatedAt() {
        return item.createdAt();
    }

    @Override
    public String getUpdatedAt() {
        return item.updatedAt();
    }
}
