package app.simplecloud.api.internal.networkcopy;

import app.simplecloud.api.group.GroupServerType;
import app.simplecloud.api.internal.model.ServerDetails;
import app.simplecloud.api.internal.model.ServerMetrics;
import app.simplecloud.api.internal.model.ServerSettings;
import app.simplecloud.api.server.ServerState;
import build.buf.gen.simplecloud.controller.v2.StatePersistentServer;
import build.buf.gen.simplecloud.controller.v2.StateServer;
import build.buf.gen.simplecloud.controller.v2.StateServerGroup;
import build.buf.gen.simplecloud.controller.v2.StateServerMetrics;
import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;
import com.google.protobuf.ByteString;
import org.jetbrains.annotations.Nullable;

import java.lang.reflect.Type;
import java.nio.ByteBuffer;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeFormatterBuilder;
import java.time.temporal.ChronoField;
import java.time.temporal.ChronoUnit;
import java.util.Map;
import java.util.UUID;

final class NetworkStateMapper {
    private static final Gson GSON = new Gson();
    private static final Type PROPERTIES_TYPE = new TypeToken<Map<String, Object>>() {
    }.getType();

    // Go's RFC3339Nano in UTC: only as many fraction digits as needed, and no point for whole seconds.
    private static final DateTimeFormatter TIMESTAMP_FORMAT = new DateTimeFormatterBuilder()
            .appendPattern("uuuu-MM-dd'T'HH:mm:ss")
            .appendFraction(ChronoField.NANO_OF_SECOND, 0, 9, true)
            .appendLiteral('Z')
            .toFormatter()
            .withZone(ZoneOffset.UTC);

    private NetworkStateMapper() {
    }

    static ServerSettings toSettings(StateServerGroup group) {
        checkServerType(group.getType());
        var configs = new SharedServerConfigs(group.getSourceType(),
                group.hasBlueprintId() ? toUuidText(group.getBlueprintId()) : null,
                group.hasImage() ? group.getImage() : null,
                group.getWorkflowsJson().toStringUtf8(),
                group.getDeploymentJson().toStringUtf8(),
                group.getScalingJson().toStringUtf8());
        return new ServerSettings(
                group.getName(), group.getType(), group.getMinMemory(), group.getMaxMemory(), group.getMaxPlayers(),
                group.getActive(), group.getPriority(), group.getTagsList(),
                readProperties(group.getPropertiesJson()), configs,
                formatTimestampMicros(group.getCreatedAtMicros()), formatTimestampMicros(group.getUpdatedAtMicros()));
    }

    static ServerSettings toSettings(StatePersistentServer server) {
        checkServerType(server.getType());
        var configs = new SharedServerConfigs(server.getSourceType(),
                server.hasBlueprintId() ? toUuidText(server.getBlueprintId()) : null,
                server.hasImage() ? server.getImage() : null,
                server.getWorkflowsJson().toStringUtf8(), null, null);
        return new ServerSettings(
                server.getName(), server.getType(), server.getMinMemory(), server.getMaxMemory(), server.getMaxPlayers(),
                server.getActive(), server.getPriority(), server.getTagsList(),
                readProperties(server.getPropertiesJson()), configs,
                formatTimestampMicros(server.getCreatedAtMicros()), formatTimestampMicros(server.getUpdatedAtMicros()));
    }

    private static void checkServerType(String type) {
        if (GroupServerType.valueOf(type) == GroupServerType.UNKNOWN_SERVER) {
            throw new IllegalArgumentException("Unknown server type");
        }
    }

    static ServerDetails toServerDetails(String networkId, StateServer server) {
        ServerState state = ServerState.valueOf(server.getState());
        if (state == ServerState.UNKNOWN_STATE) {
            throw new IllegalArgumentException("Unknown server state");
        }
        return new ServerDetails(
                toUuidText(server.getId()), networkId, server.getNumericalId(),
                server.hasServerGroupId() ? toUuidText(server.getServerGroupId()) : null,
                server.hasPersistentServerId() ? toUuidText(server.getPersistentServerId()) : null,
                server.hasServerhostId() ? toUuidText(server.getServerhostId()) : null,
                server.hasIp() ? server.getIp() : null,
                server.hasPort() ? Math.toIntExact(server.getPort()) : null,
                Math.toIntExact(server.getMinMemory()), Math.toIntExact(server.getMaxMemory()),
                Math.toIntExact(server.getMaxPlayers()), state, readProperties(server.getPropertiesJson()),
                formatTimestampMicros(server.getCreatedAtMicros()), formatTimestampMicros(server.getUpdatedAtMicros()));
    }

    static ServerMetrics toMetrics(StateServerMetrics metrics) {
        String lastActivity = "";
        if (metrics.hasLastActivityNanos()) {
            Instant time = Instant.ofEpochSecond(0, metrics.getLastActivityNanos());
            lastActivity = TIMESTAMP_FORMAT.format(time);
        }
        return new ServerMetrics(metrics.getPlayerCount(), metrics.getCpuUsage(), metrics.getMemoryUsage(), lastActivity);
    }

    private static @Nullable Map<String, Object> readProperties(ByteString json) {
        return GSON.fromJson(json.toStringUtf8(), PROPERTIES_TYPE);
    }

    // Lower-case text, so the order of the texts is the order of the id bytes.
    static String toUuidText(ByteString id) {
        if (id.size() != 16) {
            throw new IllegalArgumentException("Expected a 16-byte UUID, got " + id.size() + " bytes");
        }
        ByteBuffer bytes = id.asReadOnlyByteBuffer();
        UUID uuid = new UUID(bytes.getLong(), bytes.getLong());
        return uuid.toString();
    }

    private static String formatTimestampMicros(long micros) {
        return TIMESTAMP_FORMAT.format(Instant.EPOCH.plus(micros, ChronoUnit.MICROS));
    }
}
