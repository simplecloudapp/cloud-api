package app.simplecloud.api.group;

import org.jetbrains.annotations.Nullable;

import java.time.Instant;

/**
 * State of a server group's rolling restart.
 *
 * @param serverGroupId the server group ID
 * @param active        whether a rolling restart is running
 * @param timestamp     when the running rolling restart started, or null if none is running
 */
public record RollingRestartStatus(
        String serverGroupId, boolean active, @Nullable Instant timestamp) {}
