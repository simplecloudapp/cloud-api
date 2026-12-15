package app.simplecloud.api.internal.networkcopy;

import app.simplecloud.api.web.JSON;
import app.simplecloud.api.web.models.ModelsDeploymentConfig;
import app.simplecloud.api.web.models.ModelsPersistentServerSummary;
import app.simplecloud.api.web.models.ModelsScalingConfig;
import app.simplecloud.api.web.models.ModelsServerGroupSummary;
import app.simplecloud.api.web.models.ModelsServerSummary;
import app.simplecloud.api.web.models.ModelsSourceConfig;
import app.simplecloud.api.web.models.ModelsWorkflowsConfig;
import build.buf.gen.simplecloud.controller.v2.StatePersistentServer;
import build.buf.gen.simplecloud.controller.v2.StateServer;
import build.buf.gen.simplecloud.controller.v2.StateServerGroup;
import build.buf.gen.simplecloud.controller.v2.StateServerMetrics;
import com.google.gson.reflect.TypeToken;
import com.google.protobuf.ByteString;
import org.jetbrains.annotations.Nullable;

import java.lang.reflect.Type;
import java.math.BigDecimal;
import java.nio.ByteBuffer;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeFormatterBuilder;
import java.time.temporal.ChronoField;
import java.time.temporal.ChronoUnit;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

final class StateSummaryMapper {
    private static final Type PROPERTIES_TYPE = new TypeToken<Map<String, Object>>() {
    }.getType();

    // Go's RFC3339Nano in UTC: only as many fraction digits as needed, and no point for whole seconds.
    private static final DateTimeFormatter TIMESTAMP_FORMAT = new DateTimeFormatterBuilder()
            .appendPattern("uuuu-MM-dd'T'HH:mm:ss")
            .appendFraction(ChronoField.NANO_OF_SECOND, 0, 9, true)
            .appendLiteral('Z')
            .toFormatter()
            .withZone(ZoneOffset.UTC);

    private StateSummaryMapper() {
    }

    // The Controller omits statistics and deployment strategy from the group list.
    static ModelsServerGroupSummary buildGroupSummary(StateServerGroup group) {
        ModelsServerGroupSummary summary = new ModelsServerGroupSummary();
        summary.setServerGroupId(toUuidText(group.getId()));
        summary.setName(group.getName());
        summary.setType(group.getType());
        summary.setMinMemory(group.getMinMemory());
        summary.setMaxMemory(group.getMaxMemory());
        summary.setMaxPlayers(group.getMaxPlayers());
        summary.setPriority(group.getPriority());
        summary.setActive(group.getActive());
        summary.setTags(List.copyOf(group.getTagsList()));
        summary.setProperties(readProperties(group.getPropertiesJson()));
        summary.setDeployment(JSON.deserialize(group.getDeploymentJson().toStringUtf8(), ModelsDeploymentConfig.class));
        summary.setScaling(JSON.deserialize(group.getScalingJson().toStringUtf8(), ModelsScalingConfig.class));
        summary.setWorkflows(JSON.deserialize(group.getWorkflowsJson().toStringUtf8(), ModelsWorkflowsConfig.class));
        ByteString blueprintId = group.hasBlueprintId() ? group.getBlueprintId() : null;
        String image = group.hasImage() ? group.getImage() : null;
        summary.setSource(buildSource(group.getSourceType(), blueprintId, image));
        summary.setCreatedAt(formatTimestampMicros(group.getCreatedAtMicros()));
        summary.setUpdatedAt(formatTimestampMicros(group.getUpdatedAtMicros()));
        return summary;
    }

    static ModelsPersistentServerSummary buildPersistentServerSummary(StatePersistentServer server) {
        ModelsPersistentServerSummary summary = new ModelsPersistentServerSummary();
        summary.setPersistentServerId(toUuidText(server.getId()));
        summary.setName(server.getName());
        summary.setType(server.getType());
        summary.setMinMemory(server.getMinMemory());
        summary.setMaxMemory(server.getMaxMemory());
        summary.setMaxPlayers(server.getMaxPlayers());
        summary.setPriority(server.getPriority());
        summary.setActive(server.getActive());
        summary.setTags(List.copyOf(server.getTagsList()));
        summary.setProperties(readProperties(server.getPropertiesJson()));
        if (server.hasServerhostId()) {
            summary.setServerhostId(toUuidText(server.getServerhostId()));
        }
        summary.setWorkflows(JSON.deserialize(server.getWorkflowsJson().toStringUtf8(), ModelsWorkflowsConfig.class));
        ByteString blueprintId = server.hasBlueprintId() ? server.getBlueprintId() : null;
        String image = server.hasImage() ? server.getImage() : null;
        summary.setSource(buildSource(server.getSourceType(), blueprintId, image));
        summary.setCreatedAt(formatTimestampMicros(server.getCreatedAtMicros()));
        summary.setUpdatedAt(formatTimestampMicros(server.getUpdatedAtMicros()));
        return summary;
    }

    private static ModelsSourceConfig buildSource(String sourceType, @Nullable ByteString blueprintId, @Nullable String image) {
        ModelsSourceConfig source = new ModelsSourceConfig().type(ModelsSourceConfig.TypeEnum.fromValue(sourceType));
        if (blueprintId != null) {
            source.setBlueprint(toUuidText(blueprintId));
        }
        source.setImage(image);
        return source;
    }

    static ModelsServerSummary buildServerSummary(String networkId,
                                                   StateServer server,
                                                   @Nullable Map<String, Object> properties,
                                                   @Nullable StateServerMetrics metrics) {
        ModelsServerSummary summary = new ModelsServerSummary();
        summary.setServerId(toUuidText(server.getId()));
        summary.setNetworkId(networkId);
        if (server.hasServerGroupId()) {
            summary.setServerGroupId(toUuidText(server.getServerGroupId()));
        }
        if (server.hasPersistentServerId()) {
            summary.setPersistentServerId(toUuidText(server.getPersistentServerId()));
        }
        if (server.hasServerhostId()) {
            summary.setServerhostId(toUuidText(server.getServerhostId()));
        }
        summary.setNumericalId(server.getNumericalId());
        if (server.hasIp()) {
            summary.setIp(server.getIp());
        }
        if (server.hasPort()) {
            summary.setPort(Math.toIntExact(server.getPort()));
        }
        summary.setMinMemory(Math.toIntExact(server.getMinMemory()));
        summary.setMaxMemory(Math.toIntExact(server.getMaxMemory()));
        summary.setMaxPlayers(Math.toIntExact(server.getMaxPlayers()));
        summary.setState(ModelsServerSummary.StateEnum.fromValue(server.getState()));
        summary.setProperties(properties);
        summary.setCreatedAt(formatTimestampMicros(server.getCreatedAtMicros()));
        summary.setUpdatedAt(formatTimestampMicros(server.getUpdatedAtMicros()));
        fillMetrics(summary, metrics);
        return summary;
    }

    // Without fresh metrics the controller shows zeros and an empty last activity.
    private static void fillMetrics(ModelsServerSummary summary, @Nullable StateServerMetrics serverMetrics) {
        if (serverMetrics == null) {
            summary.setPlayerCount(0);
            summary.setCpuUsage(BigDecimal.ZERO);
            summary.setMemoryUsage(BigDecimal.ZERO);
            summary.setLastActivity("");
            return;
        }
        summary.setPlayerCount(serverMetrics.getPlayerCount());
        summary.setCpuUsage(BigDecimal.valueOf(serverMetrics.getCpuUsage()));
        summary.setMemoryUsage(BigDecimal.valueOf(serverMetrics.getMemoryUsage()));
        if (serverMetrics.hasLastActivityNanos()) {
            Instant lastActivity = Instant.ofEpochSecond(0, serverMetrics.getLastActivityNanos());
            summary.setLastActivity(TIMESTAMP_FORMAT.format(lastActivity));
        } else {
            summary.setLastActivity("");
        }
    }

    static @Nullable Map<String, Object> readProperties(ByteString json) {
        Map<String, Object> properties = JSON.deserialize(json.toStringUtf8(), PROPERTIES_TYPE);
        if (properties == null) {
            return null;
        }
        properties.replaceAll((key, value) -> readOnlyValue(value));
        return Collections.unmodifiableMap(properties);
    }

    private static @Nullable Object readOnlyValue(@Nullable Object value) {
        if (value instanceof Map<?, ?> map) {
            Map<Object, Object> result = new LinkedHashMap<>();
            map.forEach((key, nested) -> result.put(key, readOnlyValue(nested)));
            return Collections.unmodifiableMap(result);
        }
        if (value instanceof List<?> list) {
            return list.stream().map(StateSummaryMapper::readOnlyValue).toList();
        }
        return value;
    }

    // Lower-case text, so the order of the texts is the order of the id bytes.
    static String toUuidText(ByteString id) {
        ByteBuffer bytes = id.asReadOnlyByteBuffer();
        UUID uuid = new UUID(bytes.getLong(), bytes.getLong());
        return uuid.toString();
    }

    private static String formatTimestampMicros(long micros) {
        return TIMESTAMP_FORMAT.format(Instant.EPOCH.plus(micros, ChronoUnit.MICROS));
    }
}
