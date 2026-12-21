package app.simplecloud.api.internal.web;

import app.simplecloud.api.group.DeploymentConfig;
import app.simplecloud.api.group.ScalingConfig;
import app.simplecloud.api.group.SourceConfig;
import app.simplecloud.api.group.WorkflowsConfig;
import app.simplecloud.api.internal.model.ServerConfigs;
import app.simplecloud.api.web.models.ModelsDeploymentConfig;
import app.simplecloud.api.web.models.ModelsScalingConfig;
import app.simplecloud.api.web.models.ModelsServerGroupInfo;
import app.simplecloud.api.web.models.ModelsWorkflowsConfig;
import com.google.gson.Gson;
import org.jetbrains.annotations.Nullable;

import java.util.Map;

// Embedded configs are untyped. A bad section must not prevent a plugin from reading the server.
final class EmbeddedGroupConfigs implements ServerConfigs {
    private static final Gson GSON = new Gson();
    private final ModelsServerGroupInfo info;
    private volatile @Nullable ModelsWorkflowsConfig workflows;
    private volatile @Nullable ModelsDeploymentConfig deployment;
    private volatile @Nullable ModelsScalingConfig scaling;

    EmbeddedGroupConfigs(ModelsServerGroupInfo info) {
        this.info = info;
    }

    @Override
    public @Nullable SourceConfig getSource() {
        return HttpServerConfigs.toSource(info.getSource());
    }

    @Override
    public @Nullable WorkflowsConfig getWorkflows() {
        if (workflows == null) {
            workflows = readConfig(info.getWorkflowsConfig(), ModelsWorkflowsConfig.class);
        }
        return HttpServerConfigs.toWorkflows(workflows);
    }

    @Override
    public @Nullable ScalingConfig getScaling() {
        if (scaling == null) {
            scaling = readConfig(info.getScalingConfig(), ModelsScalingConfig.class);
        }
        return HttpServerConfigs.toScaling(scaling);
    }

    @Override
    public @Nullable DeploymentConfig getDeployment() {
        if (deployment == null) {
            deployment = readConfig(info.getDeploymentConfig(), ModelsDeploymentConfig.class);
        }
        if (deployment != null && deployment.getStrategy() != null) {
            return HttpServerConfigs.toDeployment(deployment);
        }
        if (info.getDeploymentStrategy() == null) {
            return HttpServerConfigs.toDeployment(deployment);
        }
        DeploymentConfig result = deployment == null ? new DeploymentConfig() : HttpServerConfigs.toDeployment(deployment);
        result.setStrategy(HttpServerConfigs.parseStrategy(info.getDeploymentStrategy()));
        return result;
    }

    private static <T> @Nullable T readConfig(@Nullable Map<String, Object> values, Class<T> type) {
        if (values == null || values.isEmpty()) {
            return null;
        }
        return GSON.fromJson(GSON.toJsonTree(values), type);
    }
}
