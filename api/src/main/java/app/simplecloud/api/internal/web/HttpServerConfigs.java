package app.simplecloud.api.internal.web;

import app.simplecloud.api.group.DeploymentConfig;
import app.simplecloud.api.group.DeploymentHost;
import app.simplecloud.api.group.DeploymentStrategy;
import app.simplecloud.api.group.ScaleDownConfig;
import app.simplecloud.api.group.ScalingConfig;
import app.simplecloud.api.group.ScalingMode;
import app.simplecloud.api.group.SourceConfig;
import app.simplecloud.api.group.SourceType;
import app.simplecloud.api.group.WorkflowWhen;
import app.simplecloud.api.group.WorkflowsConfig;
import app.simplecloud.api.internal.model.ServerConfigs;
import app.simplecloud.api.web.models.ModelsDeploymentConfig;
import app.simplecloud.api.web.models.ModelsDeploymentHost;
import app.simplecloud.api.web.models.ModelsScalingConfig;
import app.simplecloud.api.web.models.ModelsSourceConfig;
import app.simplecloud.api.web.models.ModelsSourceInfo;
import app.simplecloud.api.web.models.ModelsWorkflowsConfig;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

final class HttpServerConfigs implements ServerConfigs {
    private final @Nullable ModelsSourceConfig source;
    private final @Nullable ModelsWorkflowsConfig workflows;
    private final @Nullable ModelsDeploymentConfig deployment;
    private final @Nullable ModelsScalingConfig scaling;

    HttpServerConfigs(@Nullable ModelsSourceConfig source, @Nullable ModelsWorkflowsConfig workflows) {
        this(source, workflows, null, null);
    }

    HttpServerConfigs(@Nullable ModelsSourceConfig source, @Nullable ModelsWorkflowsConfig workflows,
                      @Nullable ModelsDeploymentConfig deployment, @Nullable ModelsScalingConfig scaling) {
        this.source = source;
        this.workflows = workflows;
        this.deployment = deployment;
        this.scaling = scaling;
    }

    @Override
    public @Nullable SourceConfig getSource() {
        if (source == null) {
            return null;
        }
        SourceConfig result = new SourceConfig();
        if (source.getType() != null) {
            result.setType(SourceType.valueOf(source.getType().name()));
        }
        result.setBlueprint(source.getBlueprint());
        result.setImage(source.getImage());
        return result;
    }

    @Override
    public @Nullable WorkflowsConfig getWorkflows() {
        return toWorkflows(workflows);
    }

    @Override
    public @Nullable DeploymentConfig getDeployment() {
        return toDeployment(deployment);
    }

    @Override
    public @Nullable ScalingConfig getScaling() {
        return toScaling(scaling);
    }

    static @Nullable SourceConfig toSource(@Nullable ModelsSourceInfo info) {
        if (info == null) {
            return null;
        }
        SourceConfig result = new SourceConfig();
        ModelsSourceConfig.TypeEnum type = ModelsSourceConfig.TypeEnum.fromValue(info.getType());
        result.setType(SourceType.valueOf(type.name()));
        if (info.getBlueprint() != null) {
            result.setBlueprint(info.getBlueprint().getId());
        }
        result.setImage(info.getImage());
        return result;
    }

    static @Nullable WorkflowsConfig toWorkflows(@Nullable ModelsWorkflowsConfig config) {
        if (config == null) {
            return null;
        }
        WorkflowsConfig result = new WorkflowsConfig();
        result.setManual(copy(config.getManual()));
        if (config.getWhen() != null) {
            WorkflowWhen when = new WorkflowWhen();
            when.setStart(copy(config.getWhen().getStart()));
            when.setStop(copy(config.getWhen().getStop()));
            result.setWhen(when);
        }
        return result;
    }

    private static @Nullable List<String> copy(@Nullable List<String> workflows) {
        return workflows == null ? null : new ArrayList<>(workflows);
    }

    static @Nullable DeploymentStrategy parseStrategy(String strategy) {
        try {
            return DeploymentStrategy.valueOf(strategy.toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException unknown) {
            return null;
        }
    }

    static @Nullable DeploymentConfig toDeployment(@Nullable ModelsDeploymentConfig config) {
        if (config == null) {
            return null;
        }
        DeploymentConfig result = new DeploymentConfig();
        if (config.getStrategy() != null) {
            result.setStrategy(parseStrategy(config.getStrategy()));
        }
        if (config.getHosts() != null) {
            DeploymentHost[] hosts = config.getHosts().stream()
                    .map(HttpServerConfigs::toDeploymentHost)
                    .toArray(DeploymentHost[]::new);
            result.setHosts(hosts);
        }
        return result;
    }

    private static DeploymentHost toDeploymentHost(ModelsDeploymentHost config) {
        DeploymentHost host = new DeploymentHost();
        host.setName(config.getName());
        host.setPriority(config.getPriority() == null ? 0 : config.getPriority());
        return host;
    }

    static @Nullable ScalingConfig toScaling(@Nullable ModelsScalingConfig config) {
        if (config == null) {
            return null;
        }
        ScalingConfig result = new ScalingConfig();
        result.setAvailableSlots(config.getAvailableSlots() == null ? 0 : config.getAvailableSlots());
        result.setMaxServers(config.getMaxServers() == null ? 0 : config.getMaxServers());
        result.setMinServers(config.getMinServers() == null ? 0 : config.getMinServers());
        if (config.getPlayerThreshold() != null) {
            result.setPlayerThreshold(config.getPlayerThreshold().doubleValue());
        }
        if (config.getScalingMode() != null) {
            result.setScalingMode(switch (config.getScalingMode()) {
                case ScalingModeSlots -> ScalingMode.SLOTS;
                case ScalingModeServers -> ScalingMode.PLAYERS;
            });
        }
        if (config.getScaleDown() != null) {
            ScaleDownConfig scaleDown = new ScaleDownConfig();
            scaleDown.setIdleTime(config.getScaleDown().getIdleTime());
            if (config.getScaleDown().getIgnorePlayers() != null) {
                scaleDown.setIgnorePlayers(config.getScaleDown().getIgnorePlayers());
            }
            result.setScaleDown(scaleDown);
        }
        return result;
    }
}
