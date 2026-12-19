package app.simplecloud.api.internal.networkcopy;

import app.simplecloud.api.server.ServerState;
import org.jetbrains.annotations.Nullable;

import java.util.Map;

/**
 * A server as the Controller's state messages carry it, with read-only properties and timestamps formatted as the
 * HTTP API formats them.
 */
record ServerItem(
        String id,
        @Nullable String serverGroupId,
        @Nullable String persistentServerId,
        @Nullable String serverhostId,
        int numericalId,
        ServerState state,
        @Nullable String ip,
        @Nullable Integer port,
        int minMemory,
        int maxMemory,
        int maxPlayers,
        @Nullable Map<String, Object> properties,
        long createdAtMicros,
        String createdAt,
        long updatedAtMicros,
        String updatedAt,
        long contentHash
) {
}
