package app.simplecloud.api.internal.config;

import app.simplecloud.api.group.DeploymentConfig;
import app.simplecloud.api.group.GroupServerType;
import app.simplecloud.api.group.ScalingConfig;
import app.simplecloud.api.group.SourceConfig;
import app.simplecloud.api.group.WorkflowsConfig;
import app.simplecloud.api.server.ServerState;
import app.simplecloud.api.web.models.ModelsDeploymentConfig;
import app.simplecloud.api.web.models.ModelsScalingConfig;
import app.simplecloud.api.web.models.ModelsSourceConfig;
import app.simplecloud.api.web.models.ModelsWorkflowsConfig;
import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;
import com.google.protobuf.ByteString;
import org.jetbrains.annotations.Nullable;

import java.nio.ByteBuffer;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeFormatterBuilder;
import java.time.temporal.ChronoField;
import java.time.temporal.ChronoUnit;
import java.util.Map;
import java.util.UUID;

/**
 * Converts the columns of the rows that the controller sends for the network copy. The results equal those of
 * its HTTP responses. The JSON columns hold the same JSON.
 */
public final class StateColumnMapper {

    private static final Gson GSON = new Gson();
    private static final TypeToken<Map<String, Object>> PROPERTIES_TYPE = new TypeToken<>() {
    };
    // The controller writes only the fraction digits that a time needs.
    private static final DateTimeFormatter TIMESTAMP_FORMAT = new DateTimeFormatterBuilder()
            .appendPattern("uuuu-MM-dd'T'HH:mm:ss")
            .appendFraction(ChronoField.NANO_OF_SECOND, 0, 9, true)
            .appendLiteral('Z')
            .toFormatter()
            .withZone(ZoneOffset.UTC);

    private StateColumnMapper() {
    }

    /** Returns null for a missing ID. */
    public static @Nullable String mapId(ByteString id) {
        if (id.isEmpty()) {
            return null;
        }
        ByteBuffer bytes = id.asReadOnlyByteBuffer();
        return new UUID(bytes.getLong(), bytes.getLong()).toString();
    }

    /** Fails for a type that this version does not know. The network is then read over HTTP. */
    public static String requireKnownType(String type) {
        return GroupServerType.valueOf(type).name();
    }

    /** Fails for a state that this version does not know, like {@link #requireKnownType}. */
    public static ServerState mapServerState(String state) {
        return ServerState.valueOf(state);
    }

    public static String formatEpochMicros(long epochMicros) {
        return TIMESTAMP_FORMAT.format(Instant.EPOCH.plus(epochMicros, ChronoUnit.MICROS));
    }

    public static String formatEpochNanos(long epochNanos) {
        return TIMESTAMP_FORMAT.format(Instant.EPOCH.plusNanos(epochNanos));
    }

    public static @Nullable Map<String, Object> mapProperties(ByteString json) {
        return GSON.fromJson(json.toStringUtf8(), PROPERTIES_TYPE);
    }

    public static @Nullable DeploymentConfig mapDeployment(ByteString json) {
        return ResponseConfigMapper.mapDeployment(parse(json, ModelsDeploymentConfig.class));
    }

    public static @Nullable ScalingConfig mapScaling(ByteString json) {
        return ResponseConfigMapper.mapScaling(parse(json, ModelsScalingConfig.class));
    }

    public static @Nullable WorkflowsConfig mapWorkflows(ByteString json) {
        return ResponseConfigMapper.mapWorkflows(parse(json, ModelsWorkflowsConfig.class));
    }

    public static @Nullable SourceConfig mapSource(String type, ByteString blueprintId, @Nullable String image) {
        ModelsSourceConfig source = new ModelsSourceConfig()
                .type(ModelsSourceConfig.TypeEnum.fromValue(type))
                .blueprint(mapId(blueprintId))
                .image(image);
        return ResponseConfigMapper.mapSource(source);
    }

    private static <T> @Nullable T parse(ByteString json, Class<T> type) {
        return GSON.fromJson(json.toStringUtf8(), type);
    }
}
