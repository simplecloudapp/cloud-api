package app.simplecloud.api.internal.config;

import app.simplecloud.api.blueprint.CreateBlueprintRequest;
import app.simplecloud.api.blueprint.RuntimeConfig;
import app.simplecloud.api.blueprint.RuntimeType;
import app.simplecloud.api.group.DeploymentConfig;
import app.simplecloud.api.group.DeploymentHost;
import app.simplecloud.api.group.DeploymentStrategy;
import app.simplecloud.api.group.GroupServerType;
import app.simplecloud.api.group.ScaleDownConfig;
import app.simplecloud.api.group.ScalingConfig;
import app.simplecloud.api.group.ScalingMode;
import app.simplecloud.api.group.WorkflowWhen;
import app.simplecloud.api.group.WorkflowsConfig;
import org.jetbrains.annotations.Nullable;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Applies dashboard-aligned defaults to create and update requests before converting them to controller payloads.
 */
public final class RequestDefaults {
    private static final int DEFAULT_MAX_PLAYERS = 50;
    private static final int DEFAULT_MAX_SERVERS = 1;
    private static final double DEFAULT_PLAYER_THRESHOLD = 0.75d;
    private static final String DEFAULT_SCALE_DOWN_IDLE_TIME = "3m";
    private static final String DEFAULT_JAVA_VERSION = "21";
    private static final List<String> DEFAULT_WORKFLOW_START = List.of("internal/setup");
    private static final List<String> DEFAULT_WORKFLOW_STOP = List.of("internal/cleanup");
    private static final List<String> DEFAULT_MANUAL_WORKFLOWS = List.of("default/backup", "default/copy-to-template");
    private static final List<String> DEFAULT_JAVA_OPTIONS = List.of("-Dcom.mojang.eula.agree=true");
    private static final List<String> DEFAULT_JAVA_ARGS = List.of("nogui");

    private RequestDefaults() {
    }

    public static GroupServerType applyTypeDefault(@Nullable GroupServerType type) {
        return type != null ? type : GroupServerType.SERVER;
    }

    public static int applyMaxPlayersDefault(@Nullable Integer maxPlayers) {
        return maxPlayers != null ? maxPlayers : DEFAULT_MAX_PLAYERS;
    }

    public static boolean applyActiveDefault(@Nullable Boolean active) {
        return active != null ? active : true;
    }

    public static Map<String, Object> applyPropertiesDefault(@Nullable Map<String, Object> properties) {
        return properties != null ? properties : Map.of();
    }

    public static List<String> applyTagsDefault(String entityName, @Nullable List<String> tags) {
        if (tags != null && !tags.isEmpty()) {
            return List.copyOf(tags);
        }
        return List.of(entityName);
    }

    public static WorkflowsConfig applyWorkflowDefaults(@Nullable WorkflowsConfig workflows) {
        WorkflowWhen sourceWhen = workflows != null ? workflows.getWhen() : null;

        WorkflowWhen effectiveWhen = WorkflowWhen.builder()
                .start(copyOrDefault(sourceWhen != null ? sourceWhen.getStart() : null, DEFAULT_WORKFLOW_START))
                .stop(copyOrDefault(sourceWhen != null ? sourceWhen.getStop() : null, DEFAULT_WORKFLOW_STOP))
                .build();

        return WorkflowsConfig.builder()
                .when(effectiveWhen)
                .manual(copyOrDefault(workflows != null ? workflows.getManual() : null, DEFAULT_MANUAL_WORKFLOWS))
                .build();
    }

    public static DeploymentConfig applyDeploymentDefaults(@Nullable DeploymentConfig deployment) {
        return DeploymentConfig.builder()
                .strategy(deployment != null && deployment.getStrategy() != null
                        ? deployment.getStrategy()
                        : DeploymentStrategy.BLACKLIST)
                .hosts(copyHosts(deployment != null ? deployment.getHosts() : null))
                .build();
    }

    public static ScalingConfig applyScalingDefaults(@Nullable ScalingConfig scaling) {
        if (scaling == null) {
            return ScalingConfig.builder()
                    .minServers(0)
                    .maxServers(DEFAULT_MAX_SERVERS)
                    .playerThreshold(DEFAULT_PLAYER_THRESHOLD)
                    .scalingMode(ScalingMode.SLOTS)
                    .scaleDown(applyScaleDownDefaults(null))
                    .build();
        }

        double playerThreshold = scaling.hasPlayerThreshold()
                ? scaling.getPlayerThreshold()
                : DEFAULT_PLAYER_THRESHOLD;
        if (scaling.hasPlayerThreshold() && (playerThreshold < 0 || playerThreshold > 1)) {
            throw new IllegalArgumentException("playerThreshold must be between 0 and 1");
        }

        return ScalingConfig.builder()
                .availableSlots(scaling.getAvailableSlots())
                .minServers(scaling.getMinServers())
                .maxServers(scaling.getMaxServers())
                .playerThreshold(playerThreshold)
                .scalingMode(scaling.getScalingMode() != null ? scaling.getScalingMode() : ScalingMode.SLOTS)
                .scaleDown(applyScaleDownDefaults(scaling.getScaleDown()))
                .build();
    }

    @Nullable
    public static CreateBlueprintRequest applyInlineBlueprintDefaults(
            @Nullable CreateBlueprintRequest inlineBlueprint,
            WorkflowsConfig workflows
    ) {
        if (inlineBlueprint == null) {
            return null;
        }

        return CreateBlueprintRequest.builder()
                .configurator(inlineBlueprint.getConfigurator())
                .minecraftVersion(inlineBlueprint.getMinecraftVersion())
                .runtimeConfig(applyRuntimeDefaults(inlineBlueprint.getRuntimeConfig()))
                .serverSoftware(inlineBlueprint.getServerSoftware())
                .serverUrl(inlineBlueprint.getServerUrl())
                .softwareVersion(inlineBlueprint.getSoftwareVersion())
                .workflowSteps(inlineBlueprint.getWorkflowSteps() != null
                        ? List.copyOf(inlineBlueprint.getWorkflowSteps())
                        : List.copyOf(Objects.requireNonNull(Objects.requireNonNull(workflows.getWhen()).getStart())))
                .build();
    }

    private static ScaleDownConfig applyScaleDownDefaults(@Nullable ScaleDownConfig scaleDown) {
        return ScaleDownConfig.builder()
                .idleTime(scaleDown != null && scaleDown.getIdleTime() != null
                        ? scaleDown.getIdleTime()
                        : DEFAULT_SCALE_DOWN_IDLE_TIME)
                .ignorePlayers(scaleDown == null || !scaleDown.hasIgnorePlayers() || scaleDown.isIgnorePlayers())
                .build();
    }

    private static RuntimeConfig applyRuntimeDefaults(@Nullable RuntimeConfig runtimeConfig) {
        RuntimeType effectiveType = runtimeConfig != null && runtimeConfig.getType() != null
                ? runtimeConfig.getType()
                : RuntimeType.JAVA;

        Map<String, Object> runtimeWith = new LinkedHashMap<>();
        if (effectiveType == RuntimeType.JAVA) {
            runtimeWith.put("version", DEFAULT_JAVA_VERSION);
            runtimeWith.put("options", DEFAULT_JAVA_OPTIONS);
            runtimeWith.put("args", DEFAULT_JAVA_ARGS);
        }

        boolean preserveExplicitWith = runtimeConfig != null && runtimeConfig.getWith() != null;
        if (preserveExplicitWith) {
            runtimeWith.putAll(runtimeConfig.getWith());
        }
        return RuntimeConfig.builder()
                .type(effectiveType)
                .with(!runtimeWith.isEmpty() || preserveExplicitWith ? runtimeWith : null)
                .build();
    }

    private static DeploymentHost[] copyHosts(@Nullable DeploymentHost[] hosts) {
        if (hosts == null || hosts.length == 0) {
            return new DeploymentHost[0];
        }

        DeploymentHost[] copy = new DeploymentHost[hosts.length];
        for (int i = 0; i < hosts.length; i++) {
            DeploymentHost source = hosts[i];
            copy[i] = source == null
                    ? DeploymentHost.builder().build()
                    : DeploymentHost.builder()
                            .name(source.getName())
                            .priority(source.getPriority())
                            .build();
        }
        return copy;
    }

    private static List<String> copyOrDefault(@Nullable List<String> values, List<String> fallback) {
        return values != null ? List.copyOf(values) : fallback;
    }
}
