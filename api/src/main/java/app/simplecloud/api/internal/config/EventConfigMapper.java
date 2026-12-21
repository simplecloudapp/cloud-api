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
import build.buf.gen.simplecloud.controller.v2.BaseServerConfig;
import build.buf.gen.simplecloud.controller.v2.ServerGroupConfig;
import build.buf.gen.simplecloud.controller.v2.ServerRuntimeInfo;
import com.google.gson.Gson;
import com.google.gson.JsonParseException;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Converts the configs of controller events.
 */
public final class EventConfigMapper {
    private static final Gson GSON = new Gson();

    private EventConfigMapper() {
    }

    /**
     * Returns the limit of the running server, or the configured limit if the event has none.
     */
    public static int selectMaxPlayers(BaseServerConfig config, @Nullable ServerRuntimeInfo runtimeInfo) {
        if (runtimeInfo != null && runtimeInfo.getMaxPlayers() >= 0) {
            return runtimeInfo.getMaxPlayers();
        }
        return config.getMaxPlayers();
    }

    /**
     * Decodes property values, which events carry as JSON text.
     */
    public static Map<String, Object> mapProperties(BaseServerConfig config) {
        Map<String, Object> properties = new HashMap<>();
        for (Map.Entry<String, String> property : config.getPropertiesMap().entrySet()) {
            properties.put(property.getKey(), decodePropertyValue(property.getValue()));
        }
        return properties;
    }

    /**
     * @throws IllegalArgumentException if the event has a source without a known type
     */
    @Nullable
    public static SourceConfig mapSource(BaseServerConfig config) {
        var protoSource = config.getSourceConfig();
        boolean isTypeSpecified = protoSource.getSourceType()
                != build.buf.gen.simplecloud.controller.v2.SourceType.SOURCE_TYPE_UNSPECIFIED;
        if (!isTypeSpecified && !protoSource.hasBlueprint() && !protoSource.hasImage()) {
            return null;
        }

        SourceConfig source = new SourceConfig();
        source.setType(mapSourceType(protoSource.getSourceType()));
        if (protoSource.hasBlueprint()) {
            source.setBlueprint(protoSource.getBlueprint().getBlueprintId());
        }
        if (protoSource.hasImage()) {
            source.setImage(protoSource.getImage().getImage());
        }
        return source;
    }

    public static WorkflowsConfig mapWorkflows(BaseServerConfig config) {
        var protoWorkflows = config.getWorkflows();
        WorkflowsConfig workflows = new WorkflowsConfig();
        workflows.setManual(new ArrayList<>(protoWorkflows.getManualList()));
        if (protoWorkflows.hasWhen()) {
            WorkflowWhen when = new WorkflowWhen();
            when.setStart(new ArrayList<>(protoWorkflows.getWhen().getStartList()));
            when.setStop(new ArrayList<>(protoWorkflows.getWhen().getStopList()));
            workflows.setWhen(when);
        }
        return workflows;
    }

    @Nullable
    public static DeploymentConfig mapDeployment(ServerGroupConfig config) {
        if (!config.hasDeployment()) {
            return null;
        }
        DeploymentConfig deployment = new DeploymentConfig();
        deployment.setStrategy(mapDeploymentStrategy(config.getDeployment().getStrategy()));
        deployment.setHosts(mapDeploymentHosts(config.getDeployment().getHostsList()));
        return deployment;
    }

    /**
     * @throws IllegalArgumentException if the event has a scaling config without a known mode
     */
    @Nullable
    public static ScalingConfig mapScaling(ServerGroupConfig config) {
        if (!config.hasScaling()) {
            return null;
        }
        var protoScaling = config.getScaling();
        ScalingConfig scaling = new ScalingConfig();
        scaling.setMinServers(protoScaling.getMinServers());
        scaling.setMaxServers(protoScaling.getMaxServers());
        scaling.setAvailableSlots(protoScaling.getAvailableSlots());
        scaling.setPlayerThreshold(protoScaling.getPlayerThreshold());
        scaling.setScalingMode(mapScalingMode(protoScaling.getScalingMode()));
        if (protoScaling.hasScaleDown()) {
            ScaleDownConfig scaleDown = new ScaleDownConfig();
            scaleDown.setIdleTime(protoScaling.getScaleDown().getIdleTime());
            scaleDown.setIgnorePlayers(protoScaling.getScaleDown().getIgnorePlayers());
            scaling.setScaleDown(scaleDown);
        }
        return scaling;
    }

    @Nullable
    private static Object decodePropertyValue(String value) {
        try {
            return GSON.fromJson(value, Object.class);
        } catch (JsonParseException notJson) {
            return value;
        }
    }

    private static SourceType mapSourceType(build.buf.gen.simplecloud.controller.v2.SourceType type) {
        return switch (type) {
            case SOURCE_TYPE_BLUEPRINT -> SourceType.BLUEPRINT;
            case SOURCE_TYPE_IMAGE -> SourceType.IMAGE;
            default -> {
                String name = type.name().replace("SOURCE_TYPE_", "").toLowerCase(Locale.ROOT);
                throw new IllegalArgumentException("Unexpected value '" + name + "'");
            }
        };
    }

    @Nullable
    private static DeploymentStrategy mapDeploymentStrategy(
            build.buf.gen.simplecloud.controller.v2.DeploymentStrategy strategy
    ) {
        return switch (strategy) {
            case DEPLOYMENT_STRATEGY_WHITELIST -> DeploymentStrategy.WHITELIST;
            case DEPLOYMENT_STRATEGY_BLACKLIST -> DeploymentStrategy.BLACKLIST;
            default -> null;
        };
    }

    private static DeploymentHost[] mapDeploymentHosts(
            List<build.buf.gen.simplecloud.controller.v2.DeploymentHost> protoHosts
    ) {
        DeploymentHost[] hosts = new DeploymentHost[protoHosts.size()];
        for (int i = 0; i < hosts.length; i++) {
            hosts[i] = new DeploymentHost();
            hosts[i].setName(protoHosts.get(i).getName());
            hosts[i].setPriority(protoHosts.get(i).getPriority());
        }
        return hosts;
    }

    private static ScalingMode mapScalingMode(build.buf.gen.simplecloud.controller.v2.ScalingMode mode) {
        return switch (mode) {
            case SCALING_MODE_SLOTS -> ScalingMode.SLOTS;
            case SCALING_MODE_SERVER -> ScalingMode.PLAYERS;
            default -> {
                String name = mode.name().replace("SCALING_MODE_", "");
                throw new IllegalArgumentException("Unexpected value '" + name + "'");
            }
        };
    }
}
