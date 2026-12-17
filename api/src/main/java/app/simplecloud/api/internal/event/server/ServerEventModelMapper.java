package app.simplecloud.api.internal.event.server;

import app.simplecloud.api.group.DeploymentConfig;
import app.simplecloud.api.group.DeploymentHost;
import app.simplecloud.api.group.DeploymentStrategy;
import app.simplecloud.api.group.Group;
import app.simplecloud.api.group.ScaleDownConfig;
import app.simplecloud.api.group.ScalingConfig;
import app.simplecloud.api.group.ScalingMode;
import app.simplecloud.api.group.SourceConfig;
import app.simplecloud.api.group.SourceType;
import app.simplecloud.api.group.WorkflowWhen;
import app.simplecloud.api.group.WorkflowsConfig;
import app.simplecloud.api.internal.ProtoConversionUtil;
import app.simplecloud.api.internal.model.EditableServerConfigs;
import app.simplecloud.api.internal.model.GroupImpl;
import app.simplecloud.api.internal.model.PersistentServerImpl;
import app.simplecloud.api.internal.model.ServerConfigs;
import app.simplecloud.api.internal.model.ServerDetails;
import app.simplecloud.api.internal.model.ServerImpl;
import app.simplecloud.api.internal.model.ServerMetrics;
import app.simplecloud.api.internal.model.ServerSettings;
import app.simplecloud.api.persistentserver.PersistentServer;
import app.simplecloud.api.server.Server;
import build.buf.gen.simplecloud.controller.v2.BaseServerConfig;
import build.buf.gen.simplecloud.controller.v2.PersistentServerConfig;
import build.buf.gen.simplecloud.controller.v2.ServerGroupConfig;
import build.buf.gen.simplecloud.controller.v2.ServerRuntimeInfo;
import build.buf.gen.simplecloud.controller.v2.ServerState;
import build.buf.gen.simplecloud.controller.v2.WorkflowConfig;
import com.google.gson.Gson;
import org.jetbrains.annotations.Nullable;

import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;

final class ServerEventModelMapper {
    private static final Gson GSON = new Gson();

    private ServerEventModelMapper() {
    }

    static Server mapServer(
            String networkId,
            String serverId,
            String serverGroupId,
            String persistentServerId,
            @Nullable BaseServerConfig config,
            @Nullable ServerRuntimeInfo runtime,
            @Nullable ServerState state,
            @Nullable ServerGroupConfig groupConfig,
            @Nullable PersistentServerConfig persistentServerConfig,
            long timestamp
    ) {
        String time = Instant.ofEpochSecond(timestamp).toString();
        String host = runtime == null ? null : nonBlank(runtime.getServerhostId());
        Group group = toGroup(serverGroupId, groupConfig, time);
        PersistentServer persistent = toPersistentServer(persistentServerId, persistentServerConfig, runtime, host, time);
        if (state == null && runtime != null) {
            state = runtime.getState();
        }
        var details = new ServerDetails(
                serverId, networkId, runtime == null ? null : runtime.getNumericalId(),
                nonBlank(serverGroupId), persistent == null ? nonBlank(persistentServerId) : persistentServerId,
                host, runtime == null ? null : runtime.getIp(), runtime == null ? null : runtime.getPort(),
                config == null ? null : config.getMinMemory(),
                config == null ? null : config.getMaxMemory(),
                config == null ? null : maxPlayers(runtime, config),
                ProtoConversionUtil.convertServerState(state), properties(config), time, time
        );
        var metrics = new ServerMetrics(runtime == null ? 0 : runtime.getPlayerCount(), null, null, null);
        return new ServerImpl(details, metrics, group, persistent);
    }

    private static @Nullable String nonBlank(@Nullable String value) {
        return value == null || value.isBlank() ? null : value;
    }

    private static int maxPlayers(@Nullable ServerRuntimeInfo runtime, BaseServerConfig config) {
        if (runtime != null && runtime.getMaxPlayers() >= 0) {
            return runtime.getMaxPlayers();
        }
        return config.getMaxPlayers();
    }

    private static Map<String, Object> properties(@Nullable BaseServerConfig config) {
        Map<String, Object> result = new HashMap<>();
        if (config != null) {
            config.getPropertiesMap().forEach((key, value) -> result.put(key, decodePropertyValue(value)));
        }
        return result;
    }

    private static Object decodePropertyValue(String value) {
        try {
            return GSON.fromJson(value, Object.class);
        } catch (Exception ignored) {
            return value;
        }
    }

    private static @Nullable Group toGroup(String id, @Nullable ServerGroupConfig config, String time) {
        if (config == null || !config.hasBaseConfig()) {
            return null;
        }
        BaseServerConfig base = config.getBaseConfig();
        var settings = ServerSettings.embeddedGroup(
                base.getName(), ProtoConversionUtil.convertServerTypeToString(base.getType()),
                new ArrayList<>(base.getTagsList()), properties(base),
                new EventGroupConfigs(config), time, time
        );
        return new GroupImpl(id, settings);
    }

    private static @Nullable PersistentServer toPersistentServer(
            String id, @Nullable PersistentServerConfig config, @Nullable ServerRuntimeInfo runtime,
            @Nullable String runtimeHost, String time
    ) {
        if (config == null || !config.hasBaseConfig()) {
            return null;
        }
        BaseServerConfig base = config.getBaseConfig();
        WorkflowConfig workflows = base.getWorkflows();
        WorkflowsConfig workflowConfig = workflows.getManualCount() == 0 && !workflows.hasWhen()
                ? null : toWorkflows(workflows);
        var configs = new EditableServerConfigs(toSource(base), workflowConfig);
        var settings = new ServerSettings(
                base.getName(), ProtoConversionUtil.convertServerTypeToString(base.getType()),
                base.getMinMemory(), base.getMaxMemory(), maxPlayers(runtime, base), base.getActive(), null,
                new ArrayList<>(base.getTagsList()), properties(base), configs, time, time
        );
        String host = config.getDeploymentHost().isBlank() ? runtimeHost : config.getDeploymentHost();
        return new PersistentServerImpl(id, settings, host, 0);
    }

    private static @Nullable SourceConfig toSource(BaseServerConfig base) {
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

    private static WorkflowsConfig toWorkflows(WorkflowConfig workflows) {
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

    private static final class EventGroupConfigs implements ServerConfigs {
        private final ServerGroupConfig config;
        private final WorkflowsConfig workflows;
        private @Nullable SourceConfig source;
        private @Nullable DeploymentConfig deployment;
        private @Nullable ScalingConfig scaling;

        private EventGroupConfigs(ServerGroupConfig config) {
            this.config = config;
            this.workflows = toWorkflows(config.getBaseConfig().getWorkflows());
        }

        @Override
        public WorkflowsConfig getWorkflows() {
            return workflows;
        }

        @Override
        public @Nullable SourceConfig getSource() {
            if (source == null) {
                source = toSource(config.getBaseConfig());
            }
            return source;
        }

        @Override
        public @Nullable DeploymentConfig getDeployment() {
            if (!config.hasDeployment()) {
                return null;
            }
            if (deployment == null) {
                var value = config.getDeployment();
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
                deployment = DeploymentConfig.builder().strategy(strategy).hosts(hosts).build();
            }
            return deployment;
        }

        @Override
        public @Nullable ScalingConfig getScaling() {
            if (!config.hasScaling()) {
                return null;
            }
            if (scaling == null) {
                var value = config.getScaling();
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
                scaling = result.build();
            }
            return scaling;
        }
    }
}
