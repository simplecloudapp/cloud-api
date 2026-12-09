package app.simplecloud.api.group;

import app.simplecloud.api.base.ServerBase;
import org.jetbrains.annotations.Nullable;

/**
 * A server group. The controller starts and stops its servers as needed, based on the {@link ScalingConfig},
 * on the serverhosts allowed by the {@link DeploymentConfig}. Servers of a group are named after it, such as
 * {@code lobby-1}.
 */
public interface Group extends ServerBase {

    /**
     * Returns the unique identifier of this server group.
     *
     * @return the group ID
     */
    String getServerGroupId();

    /**
     * Returns the deployment configuration for this group.
     *
     * <p>Defines which hosts can run servers and the deployment strategy.
     *
     * @return the deployment config, or null if not set
     */
    @Nullable DeploymentConfig getDeployment();

    /**
     * Returns whether this group is active.
     *
     * @return active flag, or null if not available
     */
    @Nullable Boolean isActive();

    /**
     * Returns the priority for this group.
     *
     * @return priority, or null if not available
     */
    @Nullable Integer getPriority();

    /**
     * Returns the scaling configuration for this group.
     *
     * <p>Defines auto-scaling behavior including min/max servers and thresholds.
     *
     * @return the scaling config, or null if not set
     */
    @Nullable ScalingConfig getScaling();
}
