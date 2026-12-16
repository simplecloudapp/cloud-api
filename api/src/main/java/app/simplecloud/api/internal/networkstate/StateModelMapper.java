package app.simplecloud.api.internal.networkstate;

import app.simplecloud.api.web.JSON;
import app.simplecloud.api.web.models.ModelsPersistentServerSummary;
import app.simplecloud.api.web.models.ModelsServerGroupSummary;
import app.simplecloud.api.web.models.ModelsServerSummary;
import build.buf.gen.simplecloud.controller.v2.StatePersistentServer;
import build.buf.gen.simplecloud.controller.v2.StateServer;
import build.buf.gen.simplecloud.controller.v2.StateServerGroup;
import build.buf.gen.simplecloud.controller.v2.StateServerMetrics;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.protobuf.ByteString;
import org.jetbrains.annotations.Nullable;

import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeFormatterBuilder;
import java.time.temporal.ChronoField;
import java.time.temporal.ChronoUnit;
import java.util.List;

/**
 * Builds the HTTP API's models from a copy's items, in the JSON shape the list endpoints answer with,
 * so that the API's classes read a copy's items exactly as they read HTTP responses.
 */
final class StateModelMapper {

    // The controller formats times with Go's RFC 3339 with nanoseconds: UTC, no trailing zeros.
    private static final DateTimeFormatter CONTROLLER_TIME_FORMAT = new DateTimeFormatterBuilder()
            .appendPattern("uuuu-MM-dd'T'HH:mm:ss")
            .appendFraction(ChronoField.NANO_OF_SECOND, 0, 9, true)
            .appendLiteral('Z')
            .toFormatter()
            .withZone(ZoneOffset.UTC);

    private final String networkId;

    StateModelMapper(String networkId) {
        this.networkId = networkId;
    }

    /**
     * Builds a server as {@code GET /v0/servers} lists it.
     *
     * @param metrics the server's metrics of the latest pulse; null when they are not fresh
     */
    ModelsServerSummary buildServerSummary(
            StateServer server,
            @Nullable StateServerGroup serverGroup,
            @Nullable StatePersistentServer persistentServer,
            @Nullable StateServerMetrics metrics
    ) {
        JsonObject json = new JsonObject();
        json.addProperty("server_id", formatId(server.getId()));
        json.addProperty("network_id", networkId);
        if (server.hasServerGroupId()) {
            json.addProperty("server_group_id", formatId(server.getServerGroupId()));
        }
        if (server.hasPersistentServerId()) {
            json.addProperty("persistent_server_id", formatId(server.getPersistentServerId()));
        }
        if (server.hasServerhostId()) {
            json.addProperty("serverhost_id", formatId(server.getServerhostId()));
        }
        json.addProperty("numerical_id", server.getNumericalId());
        if (server.hasIp()) {
            json.addProperty("ip", server.getIp());
        }
        if (server.hasPort()) {
            json.addProperty("port", server.getPort());
        }
        json.addProperty("min_memory", server.getMinMemory());
        json.addProperty("max_memory", server.getMaxMemory());
        json.addProperty("max_players", server.getMaxPlayers());
        json.addProperty("state", server.getState());
        json.add("properties", parseJson(server.getPropertiesJson()));
        addMetrics(json, metrics);
        json.addProperty("created_at", formatMicros(server.getCreatedAtMicros()));
        json.addProperty("updated_at", formatMicros(server.getUpdatedAtMicros()));
        if (serverGroup != null) {
            json.add("server_group", buildServerGroupInfo(serverGroup));
        }
        if (persistentServer != null) {
            json.add("persistent_server", buildPersistentServerInfo(persistentServer));
        }
        return JSON.getGson().fromJson(json, ModelsServerSummary.class);
    }

    /**
     * Builds a server group as {@code GET /v0/server-groups} lists it.
     */
    ModelsServerGroupSummary buildServerGroupSummary(StateServerGroup serverGroup) {
        JsonObject json = new JsonObject();
        json.addProperty("server_group_id", formatId(serverGroup.getId()));
        json.addProperty("name", serverGroup.getName());
        json.addProperty("type", serverGroup.getType());
        json.addProperty("min_memory", serverGroup.getMinMemory());
        json.addProperty("max_memory", serverGroup.getMaxMemory());
        json.addProperty("max_players", serverGroup.getMaxPlayers());
        json.addProperty("priority", serverGroup.getPriority());
        json.add("tags", toJsonArray(serverGroup.getTagsList()));
        json.add("properties", parseJson(serverGroup.getPropertiesJson()));
        json.add("deployment", parseJson(serverGroup.getDeploymentJson()));
        json.add("scaling", parseJson(serverGroup.getScalingJson()));
        json.add("workflows", parseJson(serverGroup.getWorkflowsJson()));
        json.add("source", buildSourceConfig(
                serverGroup.getSourceType(),
                serverGroup.hasBlueprintId() ? serverGroup.getBlueprintId() : null,
                serverGroup.hasImage() ? serverGroup.getImage() : null
        ));
        json.addProperty("active", serverGroup.getActive());
        json.addProperty("created_at", formatMicros(serverGroup.getCreatedAtMicros()));
        json.addProperty("updated_at", formatMicros(serverGroup.getUpdatedAtMicros()));
        return JSON.getGson().fromJson(json, ModelsServerGroupSummary.class);
    }

    /**
     * Builds a persistent server as {@code GET /v0/persistent-servers} lists it.
     *
     * @param playerCount the players on its available and in-game servers
     */
    ModelsPersistentServerSummary buildPersistentServerSummary(StatePersistentServer persistentServer, int playerCount) {
        JsonObject json = new JsonObject();
        json.addProperty("persistent_server_id", formatId(persistentServer.getId()));
        json.addProperty("name", persistentServer.getName());
        json.addProperty("type", persistentServer.getType());
        json.addProperty("min_memory", persistentServer.getMinMemory());
        json.addProperty("max_memory", persistentServer.getMaxMemory());
        json.addProperty("max_players", persistentServer.getMaxPlayers());
        json.addProperty("priority", persistentServer.getPriority());
        json.add("tags", toJsonArray(persistentServer.getTagsList()));
        json.add("properties", parseJson(persistentServer.getPropertiesJson()));
        if (persistentServer.hasServerhostId()) {
            json.addProperty("serverhost_id", formatId(persistentServer.getServerhostId()));
        }
        json.add("workflows", parseJson(persistentServer.getWorkflowsJson()));
        json.add("source", buildSourceConfig(
                persistentServer.getSourceType(),
                persistentServer.hasBlueprintId() ? persistentServer.getBlueprintId() : null,
                persistentServer.hasImage() ? persistentServer.getImage() : null
        ));
        json.addProperty("player_count", playerCount);
        json.addProperty("active", persistentServer.getActive());
        json.addProperty("created_at", formatMicros(persistentServer.getCreatedAtMicros()));
        json.addProperty("updated_at", formatMicros(persistentServer.getUpdatedAtMicros()));
        return JSON.getGson().fromJson(json, ModelsPersistentServerSummary.class);
    }

    static String formatId(ByteString id) {
        return StateCopy.toUuid(id).toString();
    }

    // The HTTP API sends zero usage and no last activity for a server without fresh metrics.
    private static void addMetrics(JsonObject json, @Nullable StateServerMetrics metrics) {
        if (metrics == null) {
            json.addProperty("player_count", 0);
            json.addProperty("cpu_usage", 0);
            json.addProperty("memory_usage", 0);
            json.addProperty("last_activity", "");
            return;
        }
        json.addProperty("player_count", metrics.getPlayerCount());
        json.addProperty("cpu_usage", metrics.getCpuUsage());
        json.addProperty("memory_usage", metrics.getMemoryUsage());
        json.addProperty("last_activity", metrics.hasLastActivityNanos()
                ? CONTROLLER_TIME_FORMAT.format(Instant.EPOCH.plusNanos(metrics.getLastActivityNanos()))
                : "");
    }

    private static JsonObject buildServerGroupInfo(StateServerGroup serverGroup) {
        JsonObject source = new JsonObject();
        source.addProperty("type", serverGroup.getSourceType());
        if (serverGroup.hasBlueprintId()) {
            JsonObject blueprint = new JsonObject();
            blueprint.addProperty("id", formatId(serverGroup.getBlueprintId()));
            source.add("blueprint", blueprint);
        }
        if (serverGroup.hasImage()) {
            source.addProperty("image", serverGroup.getImage());
        }

        JsonObject json = new JsonObject();
        json.addProperty("id", formatId(serverGroup.getId()));
        json.addProperty("name", serverGroup.getName());
        json.addProperty("type", serverGroup.getType());
        json.add("tags", toJsonArray(serverGroup.getTagsList()));
        json.add("properties", parseJson(serverGroup.getPropertiesJson()));
        json.addProperty("deployment_strategy", serverGroup.getDeploymentStrategy());
        json.add("deployment_config", parseJson(serverGroup.getDeploymentJson()));
        json.add("scaling_config", parseJson(serverGroup.getScalingJson()));
        json.add("workflows_config", parseJson(serverGroup.getWorkflowsJson()));
        json.add("source", source);
        json.addProperty("created_at", formatMicros(serverGroup.getCreatedAtMicros()));
        json.addProperty("updated_at", formatMicros(serverGroup.getUpdatedAtMicros()));
        return json;
    }

    private static JsonObject buildPersistentServerInfo(StatePersistentServer persistentServer) {
        JsonObject json = new JsonObject();
        json.addProperty("id", formatId(persistentServer.getId()));
        json.addProperty("name", persistentServer.getName());
        json.addProperty("type", persistentServer.getType());
        json.addProperty("min_memory", persistentServer.getMinMemory());
        json.addProperty("max_memory", persistentServer.getMaxMemory());
        json.addProperty("max_players", persistentServer.getMaxPlayers());
        json.add("tags", toJsonArray(persistentServer.getTagsList()));
        json.add("properties", parseJson(persistentServer.getPropertiesJson()));
        if (persistentServer.hasServerhostId()) {
            json.addProperty("serverhost_id", formatId(persistentServer.getServerhostId()));
        }
        json.add("workflows", parseJson(persistentServer.getWorkflowsJson()));
        json.add("source", buildSourceConfig(
                persistentServer.getSourceType(),
                persistentServer.hasBlueprintId() ? persistentServer.getBlueprintId() : null,
                persistentServer.hasImage() ? persistentServer.getImage() : null
        ));
        json.addProperty("active", persistentServer.getActive());
        json.addProperty("created_at", formatMicros(persistentServer.getCreatedAtMicros()));
        json.addProperty("updated_at", formatMicros(persistentServer.getUpdatedAtMicros()));
        return json;
    }

    private static JsonObject buildSourceConfig(String type, @Nullable ByteString blueprintId, @Nullable String image) {
        JsonObject source = new JsonObject();
        source.addProperty("type", type);
        if (blueprintId != null) {
            source.addProperty("blueprint", formatId(blueprintId));
        }
        if (image != null) {
            source.addProperty("image", image);
        }
        return source;
    }

    private static JsonElement parseJson(ByteString json) {
        if (json.isEmpty()) {
            return JsonNull.INSTANCE;
        }
        return JsonParser.parseString(json.toStringUtf8());
    }

    private static JsonArray toJsonArray(List<String> values) {
        JsonArray array = new JsonArray();
        values.forEach(array::add);
        return array;
    }

    private static String formatMicros(long micros) {
        return CONTROLLER_TIME_FORMAT.format(Instant.EPOCH.plus(micros, ChronoUnit.MICROS));
    }
}
