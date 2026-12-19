package app.simplecloud.api.internal.model;

import app.simplecloud.api.group.DeploymentConfig;
import app.simplecloud.api.group.ScalingConfig;
import app.simplecloud.api.group.SourceConfig;
import app.simplecloud.api.group.WorkflowsConfig;
import org.jetbrains.annotations.Nullable;

public interface ServerConfigs {
    @Nullable SourceConfig getSource();

    @Nullable WorkflowsConfig getWorkflows();

    @Nullable DeploymentConfig getDeployment();

    @Nullable ScalingConfig getScaling();
}
