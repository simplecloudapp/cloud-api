package app.simplecloud.api.internal.networkcopy;

import app.simplecloud.api.group.GroupServerType;
import app.simplecloud.api.group.SourceConfig;
import app.simplecloud.api.group.WorkflowsConfig;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Map;

/**
 * A persistent server as the Controller's state messages carry it. The configuration objects are templates that
 * nobody outside the copy sees; plugins receive copies of them.
 */
record PersistentServerItem(
        String id,
        String name,
        GroupServerType type,
        int minMemory,
        int maxMemory,
        int maxPlayers,
        int priority,
        boolean active,
        List<String> tags,
        @Nullable String serverhostId,
        SourceConfig source,
        @Nullable Map<String, Object> properties,
        @Nullable WorkflowsConfig workflows,
        long createdAtMicros,
        String createdAt,
        String updatedAt,
        long contentHash
) {
}
