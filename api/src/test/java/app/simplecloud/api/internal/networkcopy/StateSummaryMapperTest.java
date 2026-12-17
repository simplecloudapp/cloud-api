package app.simplecloud.api.internal.networkcopy;

import app.simplecloud.api.web.JSON;
import app.simplecloud.api.web.models.ModelsPersistentServerSummary;
import app.simplecloud.api.web.models.ModelsServerGroupSummary;
import app.simplecloud.api.web.models.ModelsSourceConfig;
import build.buf.gen.simplecloud.controller.v2.NetworkState;
import build.buf.gen.simplecloud.controller.v2.StatePersistentServer;
import build.buf.gen.simplecloud.controller.v2.StateServerGroup;
import com.google.protobuf.ByteString;
import org.junit.jupiter.api.Test;

import java.util.List;

import static app.simplecloud.api.internal.networkcopy.StateMessages.toUuidBytes;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

class StateSummaryMapperTest {

    private static final String GROUP_ID = "0a000000-0000-4000-8000-000000000301";
    private static final String PERSISTENT_SERVER_ID = "0c000000-0000-4000-8000-000000000401";
    private static final String BLUEPRINT_ID = "0b000000-0000-4000-8000-000000000501";
    private static final String SERVERHOST_ID = "0e000000-0000-4000-8000-000000000601";
    // 2026-11-17T09:00:00.123456Z and 2026-11-18T10:30:00Z
    private static final long CREATED_AT_MICROS = 1_794_906_000_123_456L;
    private static final long UPDATED_AT_MICROS = 1_794_997_800_000_000L;
    private static final String PROPERTIES_JSON = "{\"motd\":\"hello\",\"slots\":2}";
    private static final String DEPLOYMENT_JSON = "{\"strategy\":\"whitelist\",\"hosts\":[{\"name\":\"host-a\",\"priority\":1}]}";
    private static final String SCALING_JSON = "{\"min_servers\":1,\"max_servers\":4,\"scaling_mode\":\"SLOTS\",\"available_slots\":5,"
            + "\"player_threshold\":0.8,\"scale_down\":{\"idle_time\":\"5m\",\"ignore_players\":true}}";
    private static final String WORKFLOWS_JSON = "{\"when\":{\"start\":[\"prepare\"],\"stop\":[\"save\"]},\"manual\":[\"backup\"]}";
    private static final String SOURCE_JSON = "{\"type\":\"blueprint\",\"blueprint\":\"" + BLUEPRINT_ID + "\",\"image\":\"lobby:latest\"}";

    @Test
    void groupSummaryShowsEveryFieldOfTheRow() {
        StateServerGroup stateServerGroup = StateServerGroup.newBuilder()
                .setId(toUuidBytes(GROUP_ID))
                .setName("lobby")
                .setType("PROXY")
                .setMinMemory(512)
                .setMaxMemory(1024)
                .setMaxPlayers(20)
                .setPriority(3)
                .setActive(true)
                .addTags("a")
                .addTags("b")
                .setDeploymentStrategy("whitelist")
                .setSourceType("blueprint")
                .setBlueprintId(toUuidBytes(BLUEPRINT_ID))
                .setImage("lobby:latest")
                .setPropertiesJson(ByteString.copyFromUtf8(PROPERTIES_JSON))
                .setDeploymentJson(ByteString.copyFromUtf8(DEPLOYMENT_JSON))
                .setScalingJson(ByteString.copyFromUtf8(SCALING_JSON))
                .setWorkflowsJson(ByteString.copyFromUtf8(WORKFLOWS_JSON))
                .setCreatedAtMicros(CREATED_AT_MICROS)
                .setUpdatedAtMicros(UPDATED_AT_MICROS)
                .build();
        String expectedJson = "{\"server_group_id\":\"" + GROUP_ID + "\",\"name\":\"lobby\",\"type\":\"PROXY\","
                + "\"min_memory\":512,\"max_memory\":1024,\"max_players\":20,\"priority\":3,\"active\":true,"
                + "\"tags\":[\"a\",\"b\"],\"properties\":" + PROPERTIES_JSON + ",\"deployment\":" + DEPLOYMENT_JSON + ","
                + "\"scaling\":" + SCALING_JSON + ",\"workflows\":" + WORKFLOWS_JSON + ",\"source\":" + SOURCE_JSON + ","
                + "\"created_at\":\"2026-11-17T09:00:00.123456Z\",\"updated_at\":\"2026-11-18T10:30:00Z\"}";

        ModelsServerGroupSummary summary = StateSummaryMapper.buildGroupSummary(stateServerGroup);

        assertEquals(JSON.deserialize(expectedJson, ModelsServerGroupSummary.class), summary);
    }

    @Test
    void persistentServerSummaryShowsEveryFieldOfTheRow() {
        StatePersistentServer statePersistentServer = StatePersistentServer.newBuilder()
                .setId(toUuidBytes(PERSISTENT_SERVER_ID))
                .setName("survival")
                .setType("SERVER")
                .setMinMemory(1024)
                .setMaxMemory(4096)
                .setMaxPlayers(50)
                .setPriority(7)
                .setActive(true)
                .addTags("main")
                .setServerhostId(toUuidBytes(SERVERHOST_ID))
                .setSourceType("blueprint")
                .setBlueprintId(toUuidBytes(BLUEPRINT_ID))
                .setImage("lobby:latest")
                .setPropertiesJson(ByteString.copyFromUtf8(PROPERTIES_JSON))
                .setWorkflowsJson(ByteString.copyFromUtf8(WORKFLOWS_JSON))
                .setCreatedAtMicros(CREATED_AT_MICROS)
                .setUpdatedAtMicros(UPDATED_AT_MICROS)
                .build();
        String expectedJson = "{\"persistent_server_id\":\"" + PERSISTENT_SERVER_ID + "\",\"name\":\"survival\",\"type\":\"SERVER\","
                + "\"min_memory\":1024,\"max_memory\":4096,\"max_players\":50,\"priority\":7,\"active\":true,"
                + "\"tags\":[\"main\"],\"properties\":" + PROPERTIES_JSON + ",\"serverhost_id\":\"" + SERVERHOST_ID + "\","
                + "\"workflows\":" + WORKFLOWS_JSON + ",\"source\":" + SOURCE_JSON + ","
                + "\"created_at\":\"2026-11-17T09:00:00.123456Z\",\"updated_at\":\"2026-11-18T10:30:00Z\"}";

        ModelsPersistentServerSummary summary = StateSummaryMapper.buildPersistentServerSummary(statePersistentServer);

        assertEquals(JSON.deserialize(expectedJson, ModelsPersistentServerSummary.class), summary);
    }

    @Test
    void groupWithoutOptionalFieldsHasOnlyItsSourceTypeAndNoTags() {
        StateServerGroup stateServerGroup = StateServerGroup.newBuilder()
                .setId(toUuidBytes(GROUP_ID))
                .setSourceType("image")
                .build();

        ModelsServerGroupSummary summary = StateSummaryMapper.buildGroupSummary(stateServerGroup);

        assertEquals(new ModelsSourceConfig().type(ModelsSourceConfig.TypeEnum.IMAGE), summary.getSource());
        assertEquals(List.of(), summary.getTags());
        assertEquals(false, summary.getActive());
        assertEquals(0, summary.getPriority());
    }

    @Test
    void persistentServerWithoutOptionalFieldsHasNoServerhostAndNoTags() {
        StatePersistentServer statePersistentServer = StatePersistentServer.newBuilder()
                .setId(toUuidBytes(PERSISTENT_SERVER_ID))
                .setSourceType("image")
                .build();

        ModelsPersistentServerSummary summary = StateSummaryMapper.buildPersistentServerSummary(statePersistentServer);

        assertNull(summary.getServerhostId());
        assertEquals(new ModelsSourceConfig().type(ModelsSourceConfig.TypeEnum.IMAGE), summary.getSource());
        assertEquals(List.of(), summary.getTags());
    }

    // The controller's encoding of a config column that is {}: each key with Go's zero value.
    @Test
    void emptyDeploymentAndWorkflowsColumnsGiveConfigsWithoutValues() {
        StateServerGroup stateServerGroup = StateServerGroup.newBuilder()
                .setId(toUuidBytes(GROUP_ID))
                .setSourceType("image")
                .setDeploymentJson(ByteString.copyFromUtf8("{\"strategy\":\"\",\"hosts\":null}"))
                .setWorkflowsJson(ByteString.copyFromUtf8("{\"when\":{\"start\":null,\"stop\":null},\"manual\":null}"))
                .build();

        ModelsServerGroupSummary summary = StateSummaryMapper.buildGroupSummary(stateServerGroup);

        assertEquals("", summary.getDeployment().getStrategy());
        assertNull(summary.getDeployment().getHosts());
        assertNull(summary.getWorkflows().getWhen().getStart());
        assertNull(summary.getWorkflows().getWhen().getStop());
        assertNull(summary.getWorkflows().getManual());
    }

    // The controller sends an empty scaling mode for a scaling column that is {}, which the generated enum refuses:
    // the copy cannot be built and the client keeps reading over HTTP.
    @Test
    void anEmptyScalingColumnCannotBeRead() {
        String emptyScalingJson = "{\"min_servers\":0,\"max_servers\":0,\"scaling_mode\":\"\",\"available_slots\":0,"
                + "\"player_threshold\":0,\"scale_down\":{\"idle_time\":\"\",\"ignore_players\":false}}";
        StateServerGroup stateServerGroup = StateServerGroup.newBuilder()
                .setId(toUuidBytes(GROUP_ID))
                .setSourceType("image")
                .setScalingJson(ByteString.copyFromUtf8(emptyScalingJson))
                .build();
        NetworkState snapshot = NetworkState.newBuilder().addServerGroups(stateServerGroup).build();

        assertThrows(IllegalArgumentException.class, () -> StateSummaryMapper.buildGroupSummary(stateServerGroup));
        assertThrows(IllegalArgumentException.class, () -> IndexedNetworkState.createFromSnapshot(snapshot, "0d000000-0000-4000-8000-000000000001"));
    }
}
