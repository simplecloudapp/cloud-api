package app.simplecloud.api.internal.networkcopy;

import app.simplecloud.api.group.DeploymentConfig;
import app.simplecloud.api.group.GroupServerType;
import app.simplecloud.api.group.ScalingConfig;
import app.simplecloud.api.group.SourceConfig;
import app.simplecloud.api.group.WorkflowsConfig;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Map;

/**
 * A server group as the Controller's state messages carry it. The configuration objects are templates that nobody
 * outside the copy sees; plugins receive copies of them.
 */
record GroupItem(
        String id,
        String name,
        GroupServerType type,
        int minMemory,
        int maxMemory,
        int maxPlayers,
        int priority,
        boolean active,
        List<String> tags,
        SourceConfig source,
        @Nullable Map<String, Object> properties,
        @Nullable DeploymentConfig deployment,
        @Nullable ScalingConfig scaling,
        @Nullable WorkflowsConfig workflows,
        long createdAtMicros,
        String createdAt,
        String updatedAt,
        long contentHash
) {
}
