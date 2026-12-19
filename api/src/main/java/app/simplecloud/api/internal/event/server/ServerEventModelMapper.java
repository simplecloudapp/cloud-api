package app.simplecloud.api.internal.event.server;

import app.simplecloud.api.group.Group;
import app.simplecloud.api.internal.ProtoConversionUtil;
import app.simplecloud.api.internal.model.GroupImpl;
import app.simplecloud.api.internal.model.PersistentServerImpl;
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
import com.google.gson.Gson;
import org.jetbrains.annotations.Nullable;

import java.time.Instant;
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
                base.getTagsList(), properties(base),
                new EventServerConfigs(config), time, time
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
        var settings = new ServerSettings(
                base.getName(), ProtoConversionUtil.convertServerTypeToString(base.getType()),
                base.getMinMemory(), base.getMaxMemory(), maxPlayers(runtime, base), base.getActive(), null,
                base.getTagsList(), properties(base), new EventServerConfigs(config), time, time
        );
        String host = config.getDeploymentHost().isBlank() ? runtimeHost : config.getDeploymentHost();
        return new PersistentServerImpl(id, settings, host, 0);
    }
}
