package app.simplecloud.api.internal.event.server;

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
import build.buf.gen.simplecloud.controller.v2.BaseServerConfig;
import build.buf.gen.simplecloud.controller.v2.PersistentServerConfig;
import build.buf.gen.simplecloud.controller.v2.ServerGroupConfig;
import build.buf.gen.simplecloud.controller.v2.WorkflowConfig;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;

final class EventServerConfigs implements ServerConfigs {
    private final BaseServerConfig base;
    private final @Nullable ServerGroupConfig group;

    EventServerConfigs(ServerGroupConfig group) {
        this.base = group.getBaseConfig();
        this.group = group;
    }

    EventServerConfigs(PersistentServerConfig persistentServer) {
        this.base = persistentServer.getBaseConfig();
        this.group = null;
    }

    @Override
    public @Nullable SourceConfig getSource() {
        var source = base.getSourceConfig();
        if (!source.hasBlueprint() && !source.hasImage()
                && source.getSourceType() == build.buf.gen.simplecloud.controller.v2.SourceType.SOURCE_TYPE_UNSPECIFIED) {
            return null;
        }
        SourceType type = switch (source.getSourceType()) {
            case SOURCE_TYPE_BLUEPRINT -> SourceType.BLUEPRINT;
            case SOURCE_TYPE_IMAGE -> SourceType.IMAGE;
            case SOURCE_TYPE_UNSPECIFIED -> throw new IllegalArgumentException("Unexpected value 'unspecified'");
            case UNRECOGNIZED -> throw new IllegalArgumentException("Unexpected value 'unrecognized'");
        };
        return SourceConfig.builder()
                .type(type)
                .blueprint(source.hasBlueprint() ? source.getBlueprint().getBlueprintId() : null)
                .image(source.hasImage() ? source.getImage().getImage() : null)
                .build();
    }

    @Override
    public @Nullable WorkflowsConfig getWorkflows() {
        WorkflowConfig workflows = base.getWorkflows();
        if (group == null && workflows.getManualCount() == 0 && !workflows.hasWhen()) {
            return null;
        }
        var result = new WorkflowsConfig();
        result.setManual(new ArrayList<>(workflows.getManualList()));
        if (workflows.hasWhen()) {
            var when = workflows.getWhen();
            result.setWhen(WorkflowWhen.builder()
                    .start(new ArrayList<>(when.getStartList()))
                    .stop(new ArrayList<>(when.getStopList()))
                    .build());
        }
        return result;
    }

    @Override
    public @Nullable DeploymentConfig getDeployment() {
        if (group == null || !group.hasDeployment()) {
            return null;
        }
        var value = group.getDeployment();
        DeploymentHost[] hosts = new DeploymentHost[value.getHostsCount()];
        for (int i = 0; i < hosts.length; i++) {
            var host = value.getHosts(i);
            hosts[i] = DeploymentHost.builder().name(host.getName()).priority(host.getPriority()).build();
        }
        DeploymentStrategy strategy = switch (value.getStrategy()) {
            case DEPLOYMENT_STRATEGY_WHITELIST -> DeploymentStrategy.WHITELIST;
            case DEPLOYMENT_STRATEGY_BLACKLIST -> DeploymentStrategy.BLACKLIST;
            default -> null;
        };
        return DeploymentConfig.builder().strategy(strategy).hosts(hosts).build();
    }

    @Override
    public @Nullable ScalingConfig getScaling() {
        if (group == null || !group.hasScaling()) {
            return null;
        }
        var value = group.getScaling();
        ScalingMode mode = switch (value.getScalingMode()) {
            case SCALING_MODE_SLOTS -> ScalingMode.SLOTS;
            case SCALING_MODE_SERVER -> ScalingMode.PLAYERS;
            case SCALING_MODE_UNSPECIFIED -> throw new IllegalArgumentException("Unexpected value 'UNSPECIFIED'");
            case UNRECOGNIZED -> throw new IllegalArgumentException("Unexpected value 'UNRECOGNIZED'");
        };
        var result = ScalingConfig.builder()
                .minServers(value.getMinServers())
                .maxServers(value.getMaxServers())
                .availableSlots(value.getAvailableSlots())
                .playerThreshold(value.getPlayerThreshold())
                .scalingMode(mode);
        if (value.hasScaleDown()) {
            var down = value.getScaleDown();
            result.scaleDown(ScaleDownConfig.builder()
                    .idleTime(down.getIdleTime())
                    .ignorePlayers(down.getIgnorePlayers())
                    .build());
        }
        return result.build();
    }
}
