package app.simplecloud.api.internal.event.server;

import app.simplecloud.api.group.Group;
import app.simplecloud.api.internal.group.GroupImpl;
import app.simplecloud.api.internal.persistentserver.PersistentServerImpl;
import app.simplecloud.api.internal.server.ServerImpl;
import app.simplecloud.api.persistentserver.PersistentServer;
import app.simplecloud.api.server.Server;
import build.buf.gen.simplecloud.controller.v2.BaseServerConfig;
import build.buf.gen.simplecloud.controller.v2.PersistentServerConfig;
import build.buf.gen.simplecloud.controller.v2.ServerGroupConfig;
import build.buf.gen.simplecloud.controller.v2.ServerRuntimeInfo;
import build.buf.gen.simplecloud.controller.v2.ServerState;
import org.jetbrains.annotations.Nullable;

import java.time.Instant;

final class ServerEventModelMapper {
    private ServerEventModelMapper() {
    }

    static Server mapServer(
            String networkId,
            String serverId,
            String serverGroupId,
            String persistentServerId,
            @Nullable BaseServerConfig config,
            @Nullable ServerRuntimeInfo runtimeInfo,
            @Nullable ServerState state,
            @Nullable ServerGroupConfig groupConfig,
            @Nullable PersistentServerConfig persistentServerConfig,
            long timestamp
    ) {
        String eventTime = Instant.ofEpochSecond(timestamp).toString();

        Group group = null;
        if (groupConfig != null && groupConfig.hasBaseConfig()) {
            group = new GroupImpl(serverGroupId, groupConfig, eventTime);
        }
        PersistentServer persistentServer = null;
        if (persistentServerConfig != null && persistentServerConfig.hasBaseConfig()) {
            persistentServer = new PersistentServerImpl(
                    persistentServerId, persistentServerConfig, runtimeInfo, eventTime);
        }

        return new ServerImpl(
                networkId,
                serverId,
                serverGroupId,
                persistentServerId,
                config,
                runtimeInfo,
                state,
                group,
                persistentServer,
                eventTime
        );
    }
}
