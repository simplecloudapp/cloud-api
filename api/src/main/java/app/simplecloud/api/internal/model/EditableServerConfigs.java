package app.simplecloud.api.internal.model;

import app.simplecloud.api.group.DeploymentConfig;
import app.simplecloud.api.group.ScalingConfig;
import app.simplecloud.api.group.SourceConfig;
import app.simplecloud.api.group.WorkflowsConfig;
import org.jetbrains.annotations.Nullable;

public final class EditableServerConfigs implements ServerConfigs {
    private final @Nullable SourceConfig source;
    private final @Nullable WorkflowsConfig workflows;
    private final @Nullable DeploymentConfig deployment;
    private final @Nullable ScalingConfig scaling;

    public EditableServerConfigs(@Nullable SourceConfig source, @Nullable WorkflowsConfig workflows) {
        this(source, workflows, null, null);
    }

    public EditableServerConfigs(@Nullable SourceConfig source, @Nullable WorkflowsConfig workflows,
                                 @Nullable DeploymentConfig deployment, @Nullable ScalingConfig scaling) {
        this.source = source;
        this.workflows = workflows;
        this.deployment = deployment;
        this.scaling = scaling;
    }

    @Override
    public @Nullable SourceConfig getSource() {
        return source;
    }

    @Override
    public @Nullable WorkflowsConfig getWorkflows() {
        return workflows;
    }

    @Override
    public @Nullable DeploymentConfig getDeployment() {
        return deployment;
    }

    @Override
    public @Nullable ScalingConfig getScaling() {
        return scaling;
    }
}
