package app.simplecloud.api.group;

import app.simplecloud.api.base.ServerBase;
import org.jetbrains.annotations.Nullable;

/**
 * Represents a server group configuration.
 *
 * <p>Server groups are templates that define how server instances should be
 * created, deployed, and scaled. Each group specifies memory limits, player capacity,
 * deployment strategy, scaling behavior, and source configuration.
 *
 * <p>This interface extends {@link ServerBase} to provide common configuration access
 * alongside group-specific properties like deployment and scaling configuration.
 */
public interface Group extends ServerBase {

    /**
     * Returns the unique identifier of this server group.
     *
     * @return the group ID
     */
    String getServerGroupId();

    /**
     * Returns an editable copy of the deployment configuration, including its hosts.
     * To save changes, include the edited copy in a request to {@link GroupApi#updateGroup}.
     *
     * <p>Defines which hosts can run servers and the deployment strategy.
     *
     * @return the deployment config, or null if not set
     */
    @Nullable DeploymentConfig getDeployment();

    /**
     * Returns whether this group is active.
     *
     * @return active flag, or null if omitted from the server details
     */
    @Nullable Boolean isActive();

    /**
     * Returns the priority for this group.
     *
     * @return priority, or null if omitted from the server details
     */
    @Nullable Integer getPriority();

    /**
     * Returns an editable copy of the scaling configuration, including the scale-down settings.
     * To save changes, include the edited copy in a request to {@link GroupApi#updateGroup}.
     *
     * <p>Defines auto-scaling behavior including min/max servers and thresholds.
     *
     * @return the scaling config, or null if not set
     */
    @Nullable ScalingConfig getScaling();
}
