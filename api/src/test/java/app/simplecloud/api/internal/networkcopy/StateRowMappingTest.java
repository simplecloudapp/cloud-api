package app.simplecloud.api.internal.networkcopy;

import app.simplecloud.api.internal.group.GroupImpl;
import app.simplecloud.api.internal.persistentserver.PersistentServerImpl;
import app.simplecloud.api.internal.server.ServerImpl;
import app.simplecloud.api.web.JSON;
import app.simplecloud.api.web.models.ModelsPersistentServerSummary;
import app.simplecloud.api.web.models.ModelsServerGroupSummary;
import app.simplecloud.api.web.models.ModelsServerSummary;
import build.buf.gen.simplecloud.controller.v2.StatePersistentServer;
import build.buf.gen.simplecloud.controller.v2.StateServer;
import build.buf.gen.simplecloud.controller.v2.StateServerGroup;
import build.buf.gen.simplecloud.controller.v2.StateServerMetrics;
import com.google.gson.ExclusionStrategy;
import com.google.gson.FieldAttributes;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.protobuf.ByteString;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import static app.simplecloud.api.internal.networkcopy.StateRows.createId;
import static app.simplecloud.api.internal.networkcopy.StateRows.encodeId;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * Covers that plugins get the same object from a row as from the controller's response for that row. Both sides
 * here have the form in which the controller sends them.
 */
class StateRowMappingTest {

    // Gson cannot read exceptions. A config that cannot be read shows as a missing value.
    private static final ExclusionStrategy SKIP_EXCEPTIONS = new ExclusionStrategy() {
        @Override
        public boolean shouldSkipField(FieldAttributes field) {
            return false;
        }

        @Override
        public boolean shouldSkipClass(Class<?> type) {
            return Throwable.class.isAssignableFrom(type);
        }
    };
    private static final Gson FIELD_GSON = new GsonBuilder()
            .serializeNulls()
            .setPrettyPrinting()
            .setExclusionStrategies(SKIP_EXCEPTIONS)
            .create();

    private static final String DEPLOYMENT = """
            {"strategy":"whitelist","hosts":[{"name":"host-1","priority":2}]}""";
    private static final String SCALING = """
            {"min_servers":1,"max_servers":5,"available_slots":20,"player_threshold":0.8,"scaling_mode":"SLOTS",
            "scale_down":{"idle_time":"5m","ignore_players":true}}""";
    private static final String WORKFLOWS = """
            {"manual":["deploy"],"when":{"start":["setup"],"stop":["cleanup"]}}""";
    private static final String PROPERTIES = """
            {"text":"value","number":3,"fraction":1.5,"large":9007199254740993,"flag":true,"none":null,
            "list":[1,"two"],"nested":{"inner":{}}}""";

    @BeforeAll
    static void initializeGeneratedJson() {
        new JSON();
    }

    @Test
    void mapsAGroup() {
        StateServerGroup row = StateServerGroup.newBuilder()
                .setId(encodeId(createId(1)))
                .setName("lobby")
                .setType("PROXY")
                .setMinMemory(512)
                .setMaxMemory(1024)
                .setMaxPlayers(100)
                .setPriority(3)
                .setActive(true)
                .addTags("main")
                .setDeploymentStrategy("whitelist")
                .setSourceType("blueprint")
                .setBlueprintId(encodeId(createId(9)))
                .setPropertiesJson(ByteString.copyFromUtf8(PROPERTIES))
                .setDeploymentJson(ByteString.copyFromUtf8(DEPLOYMENT))
                .setScalingJson(ByteString.copyFromUtf8(SCALING))
                .setWorkflowsJson(ByteString.copyFromUtf8(WORKFLOWS))
                .setCreatedAtMicros(1_795_000_000_000_000L)
                .setUpdatedAtMicros(1_795_000_000_120_450L)
                .build();
        ModelsServerGroupSummary response = JSON.getGson().fromJson("""
                {"server_group_id":"%s","name":"lobby","type":"PROXY","min_memory":512,"max_memory":1024,
                "max_players":100,"priority":3,"active":true,"tags":["main"],
                "source":{"type":"blueprint","blueprint":"%s"},"properties":%s,"deployment":%s,"scaling":%s,
                "workflows":%s,"created_at":"2026-11-18T11:06:40Z","updated_at":"2026-11-18T11:06:40.12045Z"}"""
                .formatted(createId(1), createId(9), PROPERTIES, DEPLOYMENT, SCALING, WORKFLOWS), ModelsServerGroupSummary.class);

        assertSameFields(new GroupImpl(response), new GroupImpl(row));
    }

    @Test
    void mapsAGroupWithoutOptionalValues() {
        String deployment = "{\"strategy\":\"\",\"hosts\":null}";
        String workflows = "{\"manual\":null,\"when\":null}";
        StateServerGroup row = StateServerGroup.newBuilder()
                .setId(encodeId(createId(1)))
                .setName("lobby")
                .setType("SERVER")
                .setSourceType("image")
                .setImage("example/image")
                .setPropertiesJson(ByteString.copyFromUtf8("{}"))
                .setDeploymentJson(ByteString.copyFromUtf8(deployment))
                .setScalingJson(ByteString.copyFromUtf8("{}"))
                .setWorkflowsJson(ByteString.copyFromUtf8(workflows))
                .build();
        ModelsServerGroupSummary response = JSON.getGson().fromJson("""
                {"server_group_id":"%s","name":"lobby","type":"SERVER","min_memory":0,"max_memory":0,
                "max_players":0,"priority":0,"active":false,"tags":[],
                "source":{"type":"image","image":"example/image"},"properties":{},"deployment":%s,"scaling":{},
                "workflows":%s,"created_at":"1970-01-01T00:00:00Z","updated_at":"1970-01-01T00:00:00Z"}"""
                .formatted(createId(1), deployment, workflows), ModelsServerGroupSummary.class);

        assertSameFields(new GroupImpl(response), new GroupImpl(row));
    }

    @Test
    void mapsAPersistentServer() {
        StatePersistentServer row = StatePersistentServer.newBuilder()
                .setId(encodeId(createId(1)))
                .setName("build")
                .setType("SERVER")
                .setMinMemory(512)
                .setMaxMemory(1024)
                .setMaxPlayers(100)
                .setPriority(3)
                .setActive(true)
                .addTags("main")
                .setServerhostId(encodeId(createId(8)))
                .setSourceType("blueprint")
                .setBlueprintId(encodeId(createId(9)))
                .setPropertiesJson(ByteString.copyFromUtf8(PROPERTIES))
                .setWorkflowsJson(ByteString.copyFromUtf8(WORKFLOWS))
                .setCreatedAtMicros(1_795_000_000_000_000L)
                .setUpdatedAtMicros(1_795_000_000_100_000L)
                .build();
        ModelsPersistentServerSummary response = JSON.getGson().fromJson("""
                {"persistent_server_id":"%s","name":"build","type":"SERVER","min_memory":512,"max_memory":1024,
                "max_players":100,"player_count":12,"priority":3,"active":true,"tags":["main"],"serverhost_id":"%s",
                "source":{"type":"blueprint","blueprint":"%s"},"properties":%s,"workflows":%s,
                "created_at":"2026-11-18T11:06:40Z","updated_at":"2026-11-18T11:06:40.1Z"}"""
                .formatted(createId(1), createId(8), createId(9), PROPERTIES, WORKFLOWS), ModelsPersistentServerSummary.class);

        assertSameFields(new PersistentServerImpl(response), new PersistentServerImpl(row, 12));
    }

    @Test
    void mapsAServer() {
        StateServer row = StateServer.newBuilder()
                .setId(encodeId(createId(1)))
                .setServerGroupId(encodeId(createId(2)))
                .setServerhostId(encodeId(createId(3)))
                .setNumericalId(4)
                .setState("INGAME")
                .setIp("10.0.0.1")
                .setPort(25565)
                .setMinMemory(512)
                .setMaxMemory(1024)
                .setMaxPlayers(100)
                .setPropertiesJson(ByteString.copyFromUtf8(PROPERTIES))
                .setCreatedAtMicros(1_795_000_000_000_000L)
                .setUpdatedAtMicros(1_795_000_000_000_001L)
                .build();
        StateServerMetrics metrics = StateServerMetrics.newBuilder()
                .setServerId(row.getId())
                .setPlayerCount(12)
                .setCpuUsage(12.5)
                .setMemoryUsage(300.25)
                .setLastActivityNanos(1_795_000_000_123_456_789L)
                .build();
        ModelsServerSummary response = JSON.getGson().fromJson("""
                {"server_id":"%s","network_id":"network","server_group_id":"%s","serverhost_id":"%s",
                "numerical_id":4,"state":"INGAME","ip":"10.0.0.1","port":25565,"min_memory":512,"max_memory":1024,
                "max_players":100,"player_count":12,"cpu_usage":12.5,"memory_usage":300.25,"properties":%s,
                "last_activity":"2026-11-18T11:06:40.123456789Z","created_at":"2026-11-18T11:06:40Z",
                "updated_at":"2026-11-18T11:06:40.000001Z"}"""
                .formatted(createId(1), createId(2), createId(3), PROPERTIES), ModelsServerSummary.class);

        assertSameFields(new ServerImpl(response), new ServerImpl("network", row, metrics, null, null));
    }

    @Test
    void mapsAServerThatHasNotReported() {
        StateServer row = StateRows.createServer(1, 4).setState("QUEUED").build();
        ModelsServerSummary response = JSON.getGson().fromJson("""
                {"server_id":"%s","network_id":"network","numerical_id":4,"state":"QUEUED","min_memory":0,
                "max_memory":0,"max_players":0,"player_count":0,"cpu_usage":0,"memory_usage":0,"properties":{},
                "last_activity":"","created_at":"1970-01-01T00:00:00Z","updated_at":"1970-01-01T00:00:00Z"}"""
                .formatted(createId(1)), ModelsServerSummary.class);

        StateServerMetrics noMetrics = StateServerMetrics.getDefaultInstance();
        assertSameFields(new ServerImpl(response), new ServerImpl("network", row, noMetrics, null, null));
    }

    /** The network is then read over HTTP, as without a copy. */
    @Test
    void aRowWithAnUnknownStateOrTypeIsRejected() {
        StateServer server = StateRows.createServer(1, 4).setState("PAUSED").build();
        StateServerGroup group = StateRows.createGroup(1, "lobby").setType("LOBBY").build();
        StateServerMetrics noMetrics = StateServerMetrics.getDefaultInstance();

        assertThrows(IllegalArgumentException.class, () -> new ServerImpl("network", server, noMetrics, null, null));
        assertThrows(IllegalArgumentException.class, () -> new GroupImpl(group));
    }

    private static void assertSameFields(Object expected, Object actual) {
        assertEquals(FIELD_GSON.toJson(expected), FIELD_GSON.toJson(actual));
    }
}
