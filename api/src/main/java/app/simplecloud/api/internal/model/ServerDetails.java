package app.simplecloud.api.internal.model;

import app.simplecloud.api.server.ServerState;
import app.simplecloud.api.internal.values.ReadOnlyValues;
import org.jetbrains.annotations.Nullable;

import java.util.Map;

public record ServerDetails(
        @Nullable String serverId,
        @Nullable String networkId,
        @Nullable Integer numericalId,
        @Nullable String serverGroupId,
        @Nullable String persistentServerId,
        @Nullable String serverhostId,
        @Nullable String ip,
        @Nullable Integer port,
        @Nullable Integer minMemory,
        @Nullable Integer maxMemory,
        @Nullable Integer maxPlayers,
        @Nullable ServerState state,
        @Nullable Map<String, Object> properties,
        @Nullable String createdAt,
        @Nullable String updatedAt
) {
    public ServerDetails {
        properties = ReadOnlyValues.copyMap(properties);
    }
}
