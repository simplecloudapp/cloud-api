package app.simplecloud.api.internal.state;

import app.simplecloud.api.group.Group;
import app.simplecloud.api.internal.group.GroupImpl;
import app.simplecloud.api.internal.persistentserver.PersistentServerImpl;
import app.simplecloud.api.internal.server.ServerImpl;
import app.simplecloud.api.persistentserver.PersistentServer;
import app.simplecloud.api.server.Server;
import app.simplecloud.api.web.JSON;
import app.simplecloud.api.web.models.*;
import build.buf.gen.simplecloud.controller.v2.StatePersistentServer;
import build.buf.gen.simplecloud.controller.v2.StateServer;
import build.buf.gen.simplecloud.controller.v2.StateServerGroup;
import build.buf.gen.simplecloud.controller.v2.StateServerMetrics;
import com.google.gson.reflect.TypeToken;
import com.google.protobuf.ByteString;

import java.math.BigDecimal;
import java.nio.ByteBuffer;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeFormatterBuilder;
import java.time.temporal.ChronoField;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Map;
import java.util.UUID;

// Keep only immutable protobuf rows in the copy. Plugins can change the maps and configs on a result.
final class StateModels {
    private static final TypeToken<Map<String, Object>> OBJECT = new TypeToken<>() {};
    private static final DateTimeFormatter TIMESTAMP = new DateTimeFormatterBuilder()
            .appendPattern("uuuu-MM-dd'T'HH:mm:ss")
            .appendFraction(ChronoField.NANO_OF_SECOND, 0, 9, true)
            .appendLiteral('Z').toFormatter().withZone(ZoneOffset.UTC);

    private StateModels() {}

    static String id(ByteString bytes) {
        if (bytes.size() != 16) {
            throw new IllegalArgumentException("Expected a 16-byte network state ID");
        }
        ByteBuffer buffer = bytes.asReadOnlyByteBuffer();
        return new UUID(buffer.getLong(), buffer.getLong()).toString();
    }

    private static String timestamp(long micros) {
        return TIMESTAMP.format(Instant.EPOCH.plus(micros, ChronoUnit.MICROS));
    }

    private static Map<String, Object> object(ByteString json) {
        return JSON.getGson().fromJson(json.toStringUtf8(), OBJECT);
    }

    private static ModelsSourceConfig source(String type, ByteString blueprint, String image) {
        ModelsSourceConfig source = new ModelsSourceConfig();
        source.setType(ModelsSourceConfig.TypeEnum.fromValue(type));
        source.setBlueprint(blueprint.isEmpty() ? null : id(blueprint));
        source.setImage(image);
        return source;
    }

    static Group group(StateServerGroup row) {
        ModelsServerGroupSummary group = new ModelsServerGroupSummary();
        group.setServerGroupId(id(row.getId()));
        group.setName(row.getName());
        group.setType(row.getType());
        group.setMinMemory(row.getMinMemory());
        group.setMaxMemory(row.getMaxMemory());
        group.setMaxPlayers(row.getMaxPlayers());
        group.setPriority(row.getPriority());
        group.setActive(row.getActive());
        group.setTags(new ArrayList<>(row.getTagsList()));
        group.setProperties(object(row.getPropertiesJson()));
        group.setDeployment(JSON.getGson().fromJson(row.getDeploymentJson().toStringUtf8(), ModelsDeploymentConfig.class));
        group.setScaling(JSON.getGson().fromJson(row.getScalingJson().toStringUtf8(), ModelsScalingConfig.class));
        group.setWorkflows(JSON.getGson().fromJson(row.getWorkflowsJson().toStringUtf8(), ModelsWorkflowsConfig.class));
        group.setSource(source(row.getSourceType(), row.getBlueprintId(), row.hasImage() ? row.getImage() : null));
        group.setCreatedAt(timestamp(row.getCreatedAtMicros()));
        group.setUpdatedAt(timestamp(row.getUpdatedAtMicros()));
        return new GroupImpl(group);
    }

    static PersistentServer persistentServer(StatePersistentServer row, int players) {
        ModelsPersistentServerSummary server = new ModelsPersistentServerSummary();
        server.setPersistentServerId(id(row.getId()));
        server.setName(row.getName());
        server.setType(row.getType());
        server.setMinMemory(row.getMinMemory());
        server.setMaxMemory(row.getMaxMemory());
        server.setMaxPlayers(row.getMaxPlayers());
        server.setPriority(row.getPriority());
        server.setActive(row.getActive());
        server.setTags(new ArrayList<>(row.getTagsList()));
        server.setProperties(object(row.getPropertiesJson()));
        server.setPlayerCount(players);
        server.setServerhostId(row.hasServerhostId() ? id(row.getServerhostId()) : null);
        server.setWorkflows(JSON.getGson().fromJson(row.getWorkflowsJson().toStringUtf8(), ModelsWorkflowsConfig.class));
        server.setSource(source(row.getSourceType(), row.getBlueprintId(), row.hasImage() ? row.getImage() : null));
        server.setCreatedAt(timestamp(row.getCreatedAtMicros()));
        server.setUpdatedAt(timestamp(row.getUpdatedAtMicros()));
        return new PersistentServerImpl(server);
    }

    static Server server(String networkId, StateServer row, StateServerMetrics metrics,
                         StateServerGroup group, StatePersistentServer persistent) {
        ModelsServerSummary server = new ModelsServerSummary();
        server.setNetworkId(networkId);
        server.setServerId(id(row.getId()));
        server.setServerhostId(row.hasServerhostId() ? id(row.getServerhostId()) : null);
        server.setNumericalId(row.getNumericalId());
        server.setState(ModelsServerSummary.StateEnum.fromValue(row.getState()));
        server.setIp(row.hasIp() ? row.getIp() : null);
        server.setPort(row.hasPort() ? Math.toIntExact(row.getPort()) : null);
        server.setMinMemory(Math.toIntExact(row.getMinMemory()));
        server.setMaxMemory(Math.toIntExact(row.getMaxMemory()));
        server.setMaxPlayers(Math.toIntExact(row.getMaxPlayers()));
        server.setProperties(object(row.getPropertiesJson()));
        server.setPlayerCount(metrics.getPlayerCount());
        server.setCpuUsage(BigDecimal.valueOf(metrics.getCpuUsage()));
        server.setMemoryUsage(BigDecimal.valueOf(metrics.getMemoryUsage()));
        server.setLastActivity(metrics.hasLastActivityNanos()
                ? TIMESTAMP.format(Instant.EPOCH.plusNanos(metrics.getLastActivityNanos())) : "");
        server.setCreatedAt(timestamp(row.getCreatedAtMicros()));
        server.setUpdatedAt(timestamp(row.getUpdatedAtMicros()));
        if (group != null) {
            server.setServerGroupId(id(group.getId()));
            server.setServerGroup(groupInfo(group));
        } else {
            server.setPersistentServerId(id(persistent.getId()));
            server.setPersistentServer(persistentInfo(persistent));
        }
        return new ServerImpl(server);
    }

    // The HTTP server list embeds details with a different set of fields from the two standalone lists.
    private static ModelsServerGroupInfo groupInfo(StateServerGroup row) {
        ModelsServerGroupInfo group = new ModelsServerGroupInfo();
        group.setId(id(row.getId()));
        group.setName(row.getName());
        group.setType(row.getType());
        group.setTags(new ArrayList<>(row.getTagsList()));
        group.setProperties(object(row.getPropertiesJson()));
        group.setDeploymentStrategy(row.getDeploymentStrategy());
        group.setDeploymentConfig(object(row.getDeploymentJson()));
        group.setScalingConfig(object(row.getScalingJson()));
        group.setWorkflowsConfig(object(row.getWorkflowsJson()));
        ModelsSourceInfo source = new ModelsSourceInfo();
        source.setType(row.getSourceType());
        if (row.hasBlueprintId()) {
            source.setBlueprint(new ModelsBlueprintInfo().id(id(row.getBlueprintId())));
        }
        source.setImage(row.hasImage() ? row.getImage() : null);
        group.setSource(source);
        group.setCreatedAt(timestamp(row.getCreatedAtMicros()));
        group.setUpdatedAt(timestamp(row.getUpdatedAtMicros()));
        return group;
    }

    private static ModelsPersistentServerInfo persistentInfo(StatePersistentServer row) {
        ModelsPersistentServerInfo server = new ModelsPersistentServerInfo();
        server.setId(id(row.getId()));
        server.setName(row.getName());
        server.setType(row.getType());
        server.setMinMemory(row.getMinMemory());
        server.setMaxMemory(row.getMaxMemory());
        server.setMaxPlayers(row.getMaxPlayers());
        server.setActive(row.getActive());
        server.setTags(new ArrayList<>(row.getTagsList()));
        server.setProperties(object(row.getPropertiesJson()));
        server.setServerhostId(row.hasServerhostId() ? id(row.getServerhostId()) : null);
        server.setWorkflows(JSON.getGson().fromJson(row.getWorkflowsJson().toStringUtf8(), ModelsWorkflowsConfig.class));
        server.setSource(source(row.getSourceType(), row.getBlueprintId(), row.hasImage() ? row.getImage() : null));
        server.setCreatedAt(timestamp(row.getCreatedAtMicros()));
        server.setUpdatedAt(timestamp(row.getUpdatedAtMicros()));
        return server;
    }
}
