package app.simplecloud.api.internal.networkcopy;

import app.simplecloud.api.base.ServerBase;
import app.simplecloud.api.group.DeploymentConfig;
import app.simplecloud.api.group.DeploymentStrategy;
import app.simplecloud.api.group.Group;
import app.simplecloud.api.group.GroupServerType;
import app.simplecloud.api.group.ScalingConfig;
import app.simplecloud.api.group.ScalingMode;
import app.simplecloud.api.group.SourceConfig;
import app.simplecloud.api.group.SourceType;
import app.simplecloud.api.group.WorkflowsConfig;
import app.simplecloud.api.persistentserver.PersistentServer;
import build.buf.gen.simplecloud.controller.v2.NetworkState;
import build.buf.gen.simplecloud.controller.v2.StatePersistentServer;
import build.buf.gen.simplecloud.controller.v2.StateServerGroup;
import com.google.protobuf.ByteString;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static app.simplecloud.api.internal.networkcopy.StateMessages.toUuidBytes;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class NetworkStateMappingTest {

    private static final String NETWORK_ID = "0d000000-0000-4000-8000-000000000001";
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

    @Test
    void groupShowsEveryFieldOfTheRow() {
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

        Group group = readGroup(stateServerGroup);

        assertEquals(GROUP_ID, group.getServerGroupId());
        assertEquals("lobby", group.getName());
        assertEquals(GroupServerType.PROXY, group.getType());
        assertEquals(512, group.getMinMemory());
        assertEquals(1024, group.getMaxMemory());
        assertEquals(20, group.getMaxPlayers());
        assertEquals(3, group.getPriority());
        assertTrue(group.isActive());
        assertEquals(List.of("a", "b"), group.getTags());
        assertSharedFields(group);

        DeploymentConfig deployment = group.getDeployment();
        assertEquals(DeploymentStrategy.WHITELIST, deployment.getStrategy());
        assertEquals(1, deployment.getHosts().length);
        assertEquals("host-a", deployment.getHosts()[0].getName());
        assertEquals(1, deployment.getHosts()[0].getPriority());

        ScalingConfig scaling = group.getScaling();
        assertEquals(1, scaling.getMinServers());
        assertEquals(4, scaling.getMaxServers());
        assertEquals(ScalingMode.SLOTS, scaling.getScalingMode());
        assertEquals(5, scaling.getAvailableSlots());
        assertTrue(scaling.hasPlayerThreshold());
        assertEquals(0.8, scaling.getPlayerThreshold());
        assertEquals("5m", scaling.getScaleDown().getIdleTime());
        assertTrue(scaling.getScaleDown().hasIgnorePlayers());
        assertTrue(scaling.getScaleDown().isIgnorePlayers());
    }

    @Test
    void persistentServerShowsEveryFieldOfTheRow() {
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

        PersistentServer server = readPersistentServer(statePersistentServer);

        assertEquals(PERSISTENT_SERVER_ID, server.getPersistentServerId());
        assertEquals("survival", server.getName());
        assertEquals(GroupServerType.SERVER, server.getType());
        assertEquals(1024, server.getMinMemory());
        assertEquals(4096, server.getMaxMemory());
        assertEquals(50, server.getMaxPlayers());
        assertEquals(7, server.getPriority());
        assertTrue(server.isActive());
        assertEquals(List.of("main"), server.getTags());
        assertEquals(SERVERHOST_ID, server.getServerhostId());
        assertSharedFields(server);
    }

    @Test
    void groupWithoutOptionalFieldsHasOnlyItsSourceTypeAndNoTags() {
        StateServerGroup stateServerGroup = buildImageGroup().build();

        Group group = readGroup(stateServerGroup);

        assertImageSourceWithoutDetails(group.getSource());
        assertEquals(List.of(), group.getTags());
        assertFalse(group.isActive());
        assertEquals(0, group.getPriority());
        assertNull(group.getDeployment());
        assertNull(group.getScaling());
        assertNull(group.getWorkflows());
    }

    @Test
    void persistentServerWithoutOptionalFieldsHasNoServerhostAndNoTags() {
        StatePersistentServer statePersistentServer = StatePersistentServer.newBuilder()
                .setId(toUuidBytes(PERSISTENT_SERVER_ID))
                .setType("SERVER")
                .setSourceType("image")
                .build();

        PersistentServer server = readPersistentServer(statePersistentServer);

        assertNull(server.getServerhostId());
        assertImageSourceWithoutDetails(server.getSource());
        assertEquals(List.of(), server.getTags());
        assertNull(server.getWorkflows());
    }

    @Test
    void omittedScalingSettingsRemainUnset() {
        StateServerGroup stateServerGroup = buildImageGroup()
                .setScalingJson(ByteString.copyFromUtf8("{\"scaling_mode\":\"SERVERS\",\"scale_down\":{}}"))
                .build();

        ScalingConfig scaling = readGroup(stateServerGroup).getScaling();

        assertEquals(ScalingMode.PLAYERS, scaling.getScalingMode());
        assertFalse(scaling.hasPlayerThreshold());
        assertFalse(scaling.getScaleDown().hasIgnorePlayers());
    }

    @Test
    void explicitZeroAndFalseRemainSet() {
        String json = """
                {"player_threshold":0,"scale_down":{"ignore_players":false}}
                """;
        StateServerGroup group = buildImageGroup().setScalingJson(ByteString.copyFromUtf8(json)).build();

        ScalingConfig scaling = readGroup(group).getScaling();

        assertTrue(scaling.hasPlayerThreshold());
        assertEquals(0, scaling.getPlayerThreshold());
        assertTrue(scaling.getScaleDown().hasIgnorePlayers());
        assertFalse(scaling.getScaleDown().isIgnorePlayers());
    }

    // The controller fills each field of an empty config with its Go zero value.
    @Test
    void emptyDeploymentAndWorkflowsColumnsGiveConfigsWithoutValues() {
        StateServerGroup stateServerGroup = buildImageGroup()
                .setDeploymentJson(ByteString.copyFromUtf8("{\"strategy\":\"\",\"hosts\":null}"))
                .setWorkflowsJson(ByteString.copyFromUtf8("{\"when\":{\"start\":null,\"stop\":null},\"manual\":null}"))
                .build();

        Group group = readGroup(stateServerGroup);

        assertNull(group.getDeployment().getStrategy());
        assertEquals(0, group.getDeployment().getHosts().length);
        WorkflowsConfig workflows = group.getWorkflows();
        assertNull(workflows.getWhen().getStart());
        assertNull(workflows.getWhen().getStop());
        assertNull(workflows.getManual());
    }

    @Test
    void aGroupWithAnUnknownTypeCannotEnterTheCopy() {
        StateServerGroup group = buildImageGroup().setType("FUTURE").build();
        NetworkState snapshot = NetworkState.newBuilder().addServerGroups(group).build();

        assertThrows(IllegalArgumentException.class, () -> IndexedNetworkState.createFromSnapshot(snapshot, NETWORK_ID));
    }

    @Test
    void aPersistentServerWithAPlaceholderTypeCannotEnterTheCopy() {
        StatePersistentServer server = StatePersistentServer.newBuilder()
                .setId(toUuidBytes(PERSISTENT_SERVER_ID))
                .setSourceType("image")
                .setType("UNKNOWN_SERVER")
                .build();
        NetworkState snapshot = NetworkState.newBuilder().addPersistentServers(server).build();

        assertThrows(IllegalArgumentException.class, () -> IndexedNetworkState.createFromSnapshot(snapshot, NETWORK_ID));
    }

    @Test
    void anEmptyScalingColumnCannotBeRead() {
        String emptyScalingJson = "{\"min_servers\":0,\"max_servers\":0,\"scaling_mode\":\"\",\"available_slots\":0,"
                + "\"player_threshold\":0,\"scale_down\":{\"idle_time\":\"\",\"ignore_players\":false}}";
        StateServerGroup stateServerGroup = buildImageGroup()
                .setScalingJson(ByteString.copyFromUtf8(emptyScalingJson))
                .build();
        NetworkState snapshot = NetworkState.newBuilder().addServerGroups(stateServerGroup).build();

        assertThrows(IllegalArgumentException.class, () -> IndexedNetworkState.createFromSnapshot(snapshot, NETWORK_ID));
    }

    private static StateServerGroup.Builder buildImageGroup() {
        return StateServerGroup.newBuilder()
                .setId(toUuidBytes(GROUP_ID))
                .setType("SERVER")
                .setSourceType("image");
    }

    private static Group readGroup(StateServerGroup group) {
        NetworkState snapshot = NetworkState.newBuilder().addServerGroups(group).build();
        IndexedNetworkState state = IndexedNetworkState.createFromSnapshot(snapshot, NETWORK_ID);
        NetworkContents contents = new NetworkContents(state);
        return contents.findGroupById(GROUP_ID);
    }

    private static PersistentServer readPersistentServer(StatePersistentServer server) {
        NetworkState snapshot = NetworkState.newBuilder().addPersistentServers(server).build();
        IndexedNetworkState state = IndexedNetworkState.createFromSnapshot(snapshot, NETWORK_ID);
        NetworkContents contents = new NetworkContents(state);
        return contents.findPersistentServerById(PERSISTENT_SERVER_ID);
    }

    private static void assertSharedFields(ServerBase server) {
        assertEquals(Map.of("motd", "hello", "slots", 2.0), server.getProperties());
        assertEquals("2026-11-17T09:00:00.123456Z", server.getCreatedAt());
        assertEquals("2026-11-18T10:30:00Z", server.getUpdatedAt());
        SourceConfig source = server.getSource();
        assertEquals(SourceType.BLUEPRINT, source.getType());
        assertEquals(BLUEPRINT_ID, source.getBlueprint());
        assertEquals("lobby:latest", source.getImage());
        WorkflowsConfig workflows = server.getWorkflows();
        assertEquals(List.of("prepare"), workflows.getWhen().getStart());
        assertEquals(List.of("save"), workflows.getWhen().getStop());
        assertEquals(List.of("backup"), workflows.getManual());
    }

    private static void assertImageSourceWithoutDetails(SourceConfig source) {
        assertEquals(SourceType.IMAGE, source.getType());
        assertNull(source.getBlueprint());
        assertNull(source.getImage());
    }
}
