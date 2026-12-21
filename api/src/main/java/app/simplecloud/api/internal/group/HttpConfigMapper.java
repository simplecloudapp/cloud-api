package app.simplecloud.api.internal.group;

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
import app.simplecloud.api.web.models.ModelsDeploymentConfig;
import app.simplecloud.api.web.models.ModelsDeploymentHost;
import app.simplecloud.api.web.models.ModelsScaleDownConfig;
import app.simplecloud.api.web.models.ModelsScalingConfig;
import app.simplecloud.api.web.models.ModelsScalingMode;
import app.simplecloud.api.web.models.ModelsServerGroupInfo;
import app.simplecloud.api.web.models.ModelsSourceConfig;
import app.simplecloud.api.web.models.ModelsSourceInfo;
import app.simplecloud.api.web.models.ModelsWorkflowWhen;
import app.simplecloud.api.web.models.ModelsWorkflowsConfig;
import com.google.gson.Gson;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Map;

/**
 * Converts the configs of HTTP responses.
 *
 * <p>A group embedded in a server carries its deployment, scaling and workflows as untyped JSON
 * maps. The {@code toEmbedded} methods throw when such a config is invalid.</p>
 */
public final class HttpConfigMapper {
    private static final Gson GSON = new Gson();

    private HttpConfigMapper() {
    }

    @Nullable
    static DeploymentConfig toDeployment(@Nullable ModelsDeploymentConfig config) {
        if (config == null) {
            return null;
        }
        DeploymentConfig deployment = new DeploymentConfig();
        deployment.setStrategy(toDeploymentStrategy(config.getStrategy()));
        if (config.getHosts() != null) {
            deployment.setHosts(toDeploymentHosts(config.getHosts()));
        }
        return deployment;
    }

    @Nullable
    static DeploymentConfig toEmbeddedDeployment(ModelsServerGroupInfo group) {
        ModelsDeploymentConfig config = parseEmbedded(group.getDeploymentConfig(), ModelsDeploymentConfig.class);
        String separateStrategy = group.getDeploymentStrategy();
        if (separateStrategy == null) {
            return toDeployment(config);
        }
        if (config == null) {
            config = new ModelsDeploymentConfig();
        }
        if (config.getStrategy() == null) {
            config.setStrategy(separateStrategy);
        }
        return toDeployment(config);
    }

    @Nullable
    static ScalingConfig toScaling(@Nullable ModelsScalingConfig config) {
        if (config == null) {
            return null;
        }
        ScalingConfig scaling = new ScalingConfig();
        scaling.setMinServers(valueOrZero(config.getMinServers()));
        scaling.setMaxServers(valueOrZero(config.getMaxServers()));
        scaling.setAvailableSlots(valueOrZero(config.getAvailableSlots()));
        if (config.getPlayerThreshold() != null) {
            scaling.setPlayerThreshold(config.getPlayerThreshold().doubleValue());
        }
        scaling.setScalingMode(toScalingMode(config.getScalingMode()));
        scaling.setScaleDown(toScaleDown(config.getScaleDown()));
        return scaling;
    }

    @Nullable
    static ScalingConfig toEmbeddedScaling(ModelsServerGroupInfo group) {
        return toScaling(parseEmbedded(group.getScalingConfig(), ModelsScalingConfig.class));
    }

    @Nullable
    public static SourceConfig toSource(@Nullable ModelsSourceConfig config) {
        if (config == null) {
            return null;
        }
        SourceConfig source = new SourceConfig();
        source.setType(toSourceType(config.getType()));
        source.setBlueprint(config.getBlueprint());
        source.setImage(config.getImage());
        return source;
    }

    @Nullable
    static SourceConfig toEmbeddedSource(ModelsServerGroupInfo group) {
        ModelsSourceInfo info = group.getSource();
        if (info == null) {
            return null;
        }
        SourceConfig source = new SourceConfig();
        source.setType(toSourceType(ModelsSourceConfig.TypeEnum.fromValue(info.getType())));
        if (info.getBlueprint() != null) {
            source.setBlueprint(info.getBlueprint().getId());
        }
        source.setImage(info.getImage());
        return source;
    }

    @Nullable
    public static WorkflowsConfig toWorkflows(@Nullable ModelsWorkflowsConfig config) {
        if (config == null) {
            return null;
        }
        WorkflowsConfig workflows = new WorkflowsConfig();
        workflows.setManual(config.getManual());
        workflows.setWhen(toWorkflowWhen(config.getWhen()));
        return workflows;
    }

    @Nullable
    static WorkflowsConfig toEmbeddedWorkflows(ModelsServerGroupInfo group) {
        return toWorkflows(parseEmbedded(group.getWorkflowsConfig(), ModelsWorkflowsConfig.class));
    }

    @Nullable
    private static <T> T parseEmbedded(@Nullable Map<String, Object> config, Class<T> type) {
        if (config == null || config.isEmpty()) {
            return null;
        }
        // Reading from a Gson tree would silently truncate fractional and oversized integers.
        return GSON.fromJson(GSON.toJson(config), type);
    }

    @Nullable
    private static DeploymentStrategy toDeploymentStrategy(@Nullable String strategy) {
        if (strategy == null) {
            return null;
        }
        try {
            return DeploymentStrategy.valueOf(strategy.toUpperCase());
        } catch (IllegalArgumentException unknownStrategy) {
            return null;
        }
    }

    private static DeploymentHost[] toDeploymentHosts(List<ModelsDeploymentHost> configs) {
        DeploymentHost[] hosts = new DeploymentHost[configs.size()];
        for (int i = 0; i < hosts.length; i++) {
            ModelsDeploymentHost config = configs.get(i);
            hosts[i] = new DeploymentHost();
            hosts[i].setName(config.getName());
            hosts[i].setPriority(valueOrZero(config.getPriority()));
        }
        return hosts;
    }

    @Nullable
    private static ScalingMode toScalingMode(@Nullable ModelsScalingMode mode) {
        if (mode == null) {
            return null;
        }
        return switch (mode.getValue()) {
            case "SLOTS" -> ScalingMode.SLOTS;
            case "SERVERS" -> ScalingMode.PLAYERS;
            default -> null;
        };
    }

    @Nullable
    private static ScaleDownConfig toScaleDown(@Nullable ModelsScaleDownConfig config) {
        if (config == null) {
            return null;
        }
        ScaleDownConfig scaleDown = new ScaleDownConfig();
        scaleDown.setIdleTime(config.getIdleTime());
        if (config.getIgnorePlayers() != null) {
            scaleDown.setIgnorePlayers(config.getIgnorePlayers());
        }
        return scaleDown;
    }

    @Nullable
    private static SourceType toSourceType(@Nullable ModelsSourceConfig.TypeEnum type) {
        if (type == null) {
            return null;
        }
        return switch (type.getValue()) {
            case "blueprint" -> SourceType.BLUEPRINT;
            case "image" -> SourceType.IMAGE;
            default -> null;
        };
    }

    @Nullable
    private static WorkflowWhen toWorkflowWhen(@Nullable ModelsWorkflowWhen config) {
        if (config == null) {
            return null;
        }
        WorkflowWhen when = new WorkflowWhen();
        when.setStart(config.getStart());
        when.setStop(config.getStop());
        return when;
    }

    private static int valueOrZero(@Nullable Integer value) {
        return value != null ? value : 0;
    }
}
