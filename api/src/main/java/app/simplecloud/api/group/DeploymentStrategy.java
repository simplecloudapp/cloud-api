package app.simplecloud.api.group;

import org.jetbrains.annotations.ApiStatus;

/**
 * Which serverhosts may run the servers of a group.
 */
public enum DeploymentStrategy {
    /**
     * Only the listed hosts run servers. Hosts with a higher {@link DeploymentHost#priority()} are tried first.
     */
    WHITELIST,

    /**
     * All hosts except the listed ones run servers.
     */
    BLACKLIST,

    /**
     * Deploy servers to hosts randomly.
     *
     * @deprecated not supported by the controller; will be removed in 1.0.0
     */
    @Deprecated(forRemoval = true)
    @ApiStatus.ScheduledForRemoval(inVersion = "1.0.0")
    RANDOM,

    /**
     * Deploy servers to hosts based on priority (hosts with lower priority numbers are preferred).
     *
     * @deprecated not supported by the controller; will be removed in 1.0.0
     */
    @Deprecated(forRemoval = true)
    @ApiStatus.ScheduledForRemoval(inVersion = "1.0.0")
    PRIORITY,

    /**
     * Deploy servers to hosts in a round-robin fashion, distributing load evenly.
     *
     * @deprecated not supported by the controller; will be removed in 1.0.0
     */
    @Deprecated(forRemoval = true)
    @ApiStatus.ScheduledForRemoval(inVersion = "1.0.0")
    ROUND_ROBIN
}
