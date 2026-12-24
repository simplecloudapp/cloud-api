package app.simplecloud.api.internal.config;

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

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Converts the configs of HTTP responses.
 *
 * <p>A group embedded in a server carries its deployment, scaling and workflows as untyped JSON
 * maps. The {@code mapEmbedded} methods throw when such a config is invalid.</p>
 *
 * <p>Callers may edit the result. The response stays unchanged.</p>
 */
public final class ResponseConfigMapper {
    private static final Gson GSON = new Gson();

    private ResponseConfigMapper() {
    }

    @Nullable
    public static DeploymentConfig mapDeployment(@Nullable ModelsDeploymentConfig config) {
        if (config == null) {
            return null;
        }
        DeploymentConfig deployment = new DeploymentConfig();
        deployment.setStrategy(mapDeploymentStrategy(config.getStrategy()));
        if (config.getHosts() != null) {
            deployment.setHosts(mapDeploymentHosts(config.getHosts()));
        }
        return deployment;
    }

    @Nullable
    public static DeploymentConfig mapEmbeddedDeployment(ModelsServerGroupInfo group) {
        ModelsDeploymentConfig config = parseEmbedded(group.getDeploymentConfig(), ModelsDeploymentConfig.class);
        String separateStrategy = group.getDeploymentStrategy();
        if (separateStrategy == null) {
            return mapDeployment(config);
        }
        if (config == null) {
            config = new ModelsDeploymentConfig();
        }
        if (config.getStrategy() == null) {
            config.setStrategy(separateStrategy);
        }
        return mapDeployment(config);
    }

    @Nullable
    public static ScalingConfig mapScaling(@Nullable ModelsScalingConfig config) {
        if (config == null) {
            return null;
        }
        ScalingConfig scaling = new ScalingConfig();
        scaling.setMinServers(zeroIfNull(config.getMinServers()));
        scaling.setMaxServers(zeroIfNull(config.getMaxServers()));
        scaling.setAvailableSlots(zeroIfNull(config.getAvailableSlots()));
        if (config.getPlayerThreshold() != null) {
            scaling.setPlayerThreshold(config.getPlayerThreshold().doubleValue());
        }
        scaling.setScalingMode(mapScalingMode(config.getScalingMode()));
        scaling.setScaleDown(mapScaleDown(config.getScaleDown()));
        return scaling;
    }

    @Nullable
    public static ScalingConfig mapEmbeddedScaling(ModelsServerGroupInfo group) {
        return mapScaling(parseEmbedded(group.getScalingConfig(), ModelsScalingConfig.class));
    }

    @Nullable
    public static SourceConfig mapSource(@Nullable ModelsSourceConfig config) {
        if (config == null) {
            return null;
        }
        SourceConfig source = new SourceConfig();
        source.setType(mapSourceType(config.getType()));
        source.setBlueprint(config.getBlueprint());
        source.setImage(config.getImage());
        return source;
    }

    @Nullable
    public static SourceConfig mapEmbeddedSource(ModelsServerGroupInfo group) {
        ModelsSourceInfo info = group.getSource();
        if (info == null) {
            return null;
        }
        SourceConfig source = new SourceConfig();
        source.setType(mapSourceType(ModelsSourceConfig.TypeEnum.fromValue(info.getType())));
        if (info.getBlueprint() != null) {
            source.setBlueprint(info.getBlueprint().getId());
        }
        source.setImage(info.getImage());
        return source;
    }

    @Nullable
    public static WorkflowsConfig mapWorkflows(@Nullable ModelsWorkflowsConfig config) {
        if (config == null) {
            return null;
        }
        WorkflowsConfig workflows = new WorkflowsConfig();
        workflows.setManual(copyEditable(config.getManual()));
        workflows.setWhen(mapWorkflowWhen(config.getWhen()));
        return workflows;
    }

    @Nullable
    public static WorkflowsConfig mapEmbeddedWorkflows(ModelsServerGroupInfo group) {
        return mapWorkflows(parseEmbedded(group.getWorkflowsConfig(), ModelsWorkflowsConfig.class));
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
    private static DeploymentStrategy mapDeploymentStrategy(@Nullable String strategy) {
        if (strategy == null) {
            return null;
        }
        try {
            return DeploymentStrategy.valueOf(strategy.toUpperCase());
        } catch (IllegalArgumentException unknownStrategy) {
            return null;
        }
    }

    private static DeploymentHost[] mapDeploymentHosts(List<ModelsDeploymentHost> configs) {
        DeploymentHost[] hosts = new DeploymentHost[configs.size()];
        for (int i = 0; i < hosts.length; i++) {
            ModelsDeploymentHost config = configs.get(i);
            hosts[i] = new DeploymentHost();
            hosts[i].setName(config.getName());
            hosts[i].setPriority(zeroIfNull(config.getPriority()));
        }
        return hosts;
    }

    @Nullable
    private static ScalingMode mapScalingMode(@Nullable ModelsScalingMode mode) {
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
    private static ScaleDownConfig mapScaleDown(@Nullable ModelsScaleDownConfig config) {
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
    private static SourceType mapSourceType(@Nullable ModelsSourceConfig.TypeEnum type) {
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
    private static WorkflowWhen mapWorkflowWhen(@Nullable ModelsWorkflowWhen config) {
        if (config == null) {
            return null;
        }
        WorkflowWhen when = new WorkflowWhen();
        when.setStart(copyEditable(config.getStart()));
        when.setStop(copyEditable(config.getStop()));
        return when;
    }

    private static @Nullable List<String> copyEditable(@Nullable List<String> steps) {
        return steps != null ? new ArrayList<>(steps) : null;
    }

    private static int zeroIfNull(@Nullable Integer value) {
        return value != null ? value : 0;
    }
}
