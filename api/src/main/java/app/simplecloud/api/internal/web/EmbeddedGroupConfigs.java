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
    private SourceConfig source;
    private WorkflowsConfig workflows;
    private DeploymentConfig deployment;
    private ScalingConfig scaling;

    EmbeddedGroupConfigs(ModelsServerGroupInfo info) {
        this.info = info;
    }

    @Override
    public @Nullable SourceConfig getSource() {
        if (source == null) {
            source = HttpServerConfigs.toSource(info.getSource());
        }
        return source;
    }

    @Override
    public @Nullable WorkflowsConfig getWorkflows() {
        if (workflows == null) {
            var config = readConfig(info.getWorkflowsConfig(), ModelsWorkflowsConfig.class);
            workflows = HttpServerConfigs.toWorkflows(config);
        }
        return workflows;
    }

    @Override
    public @Nullable ScalingConfig getScaling() {
        if (scaling == null) {
            var config = readConfig(info.getScalingConfig(), ModelsScalingConfig.class);
            scaling = HttpServerConfigs.toScaling(config);
        }
        return scaling;
    }

    @Override
    public @Nullable DeploymentConfig getDeployment() {
        if (deployment == null) {
            deployment = readDeployment();
        }
        return deployment;
    }

    private @Nullable DeploymentConfig readDeployment() {
        var config = readConfig(info.getDeploymentConfig(), ModelsDeploymentConfig.class);
        if (config != null && config.getStrategy() != null) {
            return HttpServerConfigs.toDeployment(config);
        }
        if (info.getDeploymentStrategy() == null) {
            return HttpServerConfigs.toDeployment(config);
        }
        DeploymentConfig result = config == null ? new DeploymentConfig() : HttpServerConfigs.toDeployment(config);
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
