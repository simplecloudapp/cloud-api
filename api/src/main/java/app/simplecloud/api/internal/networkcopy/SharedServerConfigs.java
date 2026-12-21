package app.simplecloud.api.internal.networkcopy;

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
import com.google.gson.FieldNamingPolicy;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

// Parse once when a row changes. Plugins can edit each returned config without changing the shared copy.
final class SharedServerConfigs implements ServerConfigs {
    private static final Gson GSON = new GsonBuilder()
            .setFieldNamingPolicy(FieldNamingPolicy.LOWER_CASE_WITH_UNDERSCORES)
            .create();

    private final SourceType sourceType;
    private final @Nullable String blueprintId;
    private final @Nullable String image;
    private final @Nullable Workflows workflows;
    private final @Nullable Deployment deployment;
    private final @Nullable Scaling scaling;
    private final @Nullable ScalingMode scalingMode;

    SharedServerConfigs(String sourceType, @Nullable String blueprintId, @Nullable String image,
                        String workflowsJson, @Nullable String deploymentJson, @Nullable String scalingJson) {
        this.sourceType = switch (sourceType) {
            case "blueprint" -> SourceType.BLUEPRINT;
            case "image" -> SourceType.IMAGE;
            default -> throw new IllegalArgumentException("Invalid source type: " + sourceType);
        };
        this.blueprintId = blueprintId;
        this.image = image;
        workflows = GSON.fromJson(workflowsJson, Workflows.class);
        deployment = GSON.fromJson(deploymentJson, Deployment.class);
        scaling = GSON.fromJson(scalingJson, Scaling.class);
        scalingMode = scaling == null ? null : parseScalingMode(scaling.scalingMode());
    }

    @Override
    public SourceConfig getSource() {
        return SourceConfig.builder().type(sourceType).blueprint(blueprintId).image(image).build();
    }

    private record Deployment(String strategy, List<Host> hosts) {
    }

    private record Host(String name, int priority) {
    }

    @Override
    public @Nullable DeploymentConfig getDeployment() {
        if (deployment == null) {
            return null;
        }
        DeploymentConfig result = new DeploymentConfig();
        if (deployment.hosts() != null) {
            result.setHosts(buildHosts(deployment.hosts()));
        }
        if (deployment.strategy() != null) {
            result.setStrategy(parseStrategy(deployment.strategy()));
        }
        return result;
    }

    private static DeploymentHost[] buildHosts(List<Host> hosts) {
        DeploymentHost[] result = new DeploymentHost[hosts.size()];
        for (int i = 0; i < result.length; i++) {
            Host host = hosts.get(i);
            result[i] = DeploymentHost.builder().name(host.name()).priority(host.priority()).build();
        }
        return result;
    }

    private static @Nullable DeploymentStrategy parseStrategy(String strategy) {
        try {
            return DeploymentStrategy.valueOf(strategy.toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException unknown) {
            return null;
        }
    }

    private record Scaling(int minServers, int maxServers, int availableSlots,
                           Double playerThreshold, String scalingMode, ScaleDown scaleDown) {
    }

    private record ScaleDown(String idleTime, Boolean ignorePlayers) {
    }

    @Override
    public @Nullable ScalingConfig getScaling() {
        if (scaling == null) {
            return null;
        }
        ScalingConfig result = new ScalingConfig();
        result.setMinServers(scaling.minServers());
        result.setMaxServers(scaling.maxServers());
        result.setAvailableSlots(scaling.availableSlots());
        result.setScalingMode(scalingMode);
        if (scaling.playerThreshold() != null) {
            result.setPlayerThreshold(scaling.playerThreshold());
        }
        if (scaling.scaleDown() != null) {
            result.setScaleDown(toScaleDownConfig(scaling.scaleDown()));
        }
        return result;
    }

    private static @Nullable ScalingMode parseScalingMode(@Nullable String mode) {
        if (mode == null) {
            return null;
        }
        return switch (mode) {
            case "SLOTS" -> ScalingMode.SLOTS;
            case "SERVERS" -> ScalingMode.PLAYERS;
            default -> throw new IllegalArgumentException("Invalid scaling mode: " + mode);
        };
    }

    private static ScaleDownConfig toScaleDownConfig(ScaleDown value) {
        ScaleDownConfig result = new ScaleDownConfig();
        result.setIdleTime(value.idleTime());
        if (value.ignorePlayers() != null) {
            result.setIgnorePlayers(value.ignorePlayers());
        }
        return result;
    }

    // Missing lists default to empty. An explicit JSON null stays null.
    private static final class Workflows {
        List<String> manual = new ArrayList<>();
        When when;
    }

    private static final class When {
        List<String> start = new ArrayList<>();
        List<String> stop = new ArrayList<>();
    }

    @Override
    public @Nullable WorkflowsConfig getWorkflows() {
        if (workflows == null) {
            return null;
        }
        WorkflowsConfig result = new WorkflowsConfig();
        result.setManual(copy(workflows.manual));
        if (workflows.when != null) {
            result.setWhen(WorkflowWhen.builder()
                    .start(copy(workflows.when.start))
                    .stop(copy(workflows.when.stop))
                    .build());
        }
        return result;
    }

    private static @Nullable List<String> copy(@Nullable List<String> names) {
        return names == null ? null : new ArrayList<>(names);
    }
}
