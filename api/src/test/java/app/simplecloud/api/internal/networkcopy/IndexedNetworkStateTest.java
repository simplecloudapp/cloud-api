package app.simplecloud.api.internal.networkcopy;

import app.simplecloud.api.group.Group;
import app.simplecloud.api.persistentserver.PersistentServer;
import app.simplecloud.api.server.Server;
import app.simplecloud.api.server.ServerState;
import build.buf.gen.simplecloud.controller.v2.NetworkState;
import build.buf.gen.simplecloud.controller.v2.StateBatch;
import build.buf.gen.simplecloud.controller.v2.StatePersistentServer;
import build.buf.gen.simplecloud.controller.v2.StateServer;
import build.buf.gen.simplecloud.controller.v2.StateServerGroup;
import build.buf.gen.simplecloud.controller.v2.StateServerMetrics;
import com.google.protobuf.ByteString;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static app.simplecloud.api.internal.networkcopy.StateMessages.buildStatePersistentServer;
import static app.simplecloud.api.internal.networkcopy.StateMessages.buildStateServerGroup;
import static app.simplecloud.api.internal.networkcopy.StateMessages.toUuidBytes;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

class IndexedNetworkStateTest {

    private static final String NETWORK_ID = "0d000000-0000-4000-8000-000000000001";
    private static final String GROUP_A_ID = "0a000000-0000-4000-8000-000000000301";
    // Its first byte is 0xfb, so a signed comparison of the id bytes would sort it before GROUP_A_ID.
    private static final String GROUP_B_ID = "fb000000-0000-4000-8000-000000000302";
    private static final String PERSISTENT_SERVER_ID = "0c000000-0000-4000-8000-000000000401";
    private static final String SERVERHOST_ID = "0e000000-0000-4000-8000-000000000601";

    @Test
    void serverShowsEveryFieldOfTheRowAndItsMetrics() {
        String serverId = "00000000-0000-4000-8000-000000000201";
        StateServer stateServer = StateServer.newBuilder()
                .setId(toUuidBytes(serverId))
                .setServerGroupId(toUuidBytes(GROUP_A_ID))
                .setServerhostId(toUuidBytes(SERVERHOST_ID))
                .setNumericalId(3)
                .setState("INGAME")
                .setIp("10.0.0.5")
                .setPort(25566)
                .setMinMemory(512)
                .setMaxMemory(1024)
                .setMaxPlayers(20)
                .setPropertiesJson(ByteString.copyFromUtf8("{\"motd\":\"hello\",\"slots\":2}"))
                .setCreatedAtMicros(1794909600000000L)
                .setUpdatedAtMicros(1794909600000001L)
                .build();
        StateServerMetrics metrics = StateServerMetrics.newBuilder()
                .setServerId(stateServer.getId())
                .setPlayerCount(4)
                .setCpuUsage(0.25)
                .setMemoryUsage(768.5)
                .setLastActivityNanos(1794916740500000000L)
                .build();
        NetworkState snapshot = NetworkState.newBuilder()
                .addServers(stateServer)
                .addMetrics(metrics)
                .build();

        IndexedNetworkState state = IndexedNetworkState.createFromSnapshot(snapshot, NETWORK_ID);
        NetworkContents contents = new NetworkContents(state);
        Server server = contents.findServerById(serverId);

        assertEquals(serverId, server.getServerId());
        assertEquals(NETWORK_ID, server.getNetworkId());
        assertEquals(GROUP_A_ID, server.getServerGroupId());
        assertEquals(SERVERHOST_ID, server.getServerhostId());
        assertEquals(3, server.getNumericalId());
        assertEquals(ServerState.INGAME, server.getState());
        assertEquals("10.0.0.5", server.getIp());
        assertEquals(25566, server.getPort());
        assertEquals(512, server.getMinMemory());
        assertEquals(1024, server.getMaxMemory());
        assertEquals(20, server.getMaxPlayers());
        assertEquals(Map.of("motd", "hello", "slots", 2.0), server.getProperties());
        assertEquals("2026-11-17T10:00:00Z", server.getCreatedAt());
        assertEquals("2026-11-17T10:00:00.000001Z", server.getUpdatedAt());
        assertEquals(4, server.getPlayerCount());
        assertEquals(0.25, server.getCpuUsage());
        assertEquals(768.5, server.getMemoryUsage());
        assertEquals("2026-11-17T11:59:00.5Z", server.getLastActivity());
    }

    @Test
    void serverWithoutOptionalFieldsHasNoServerhostAddressOrMetrics() {
        String serverId = "00000000-0000-4000-8000-000000000201";
        StateServer stateServer = buildStateServerOfPersistentServer(serverId);
        NetworkState snapshot = NetworkState.newBuilder().addServers(stateServer).build();

        IndexedNetworkState state = IndexedNetworkState.createFromSnapshot(snapshot, NETWORK_ID);
        NetworkContents contents = new NetworkContents(state);
        Server server = contents.findServerById(serverId);

        assertNull(server.getServerGroupId());
        assertEquals(PERSISTENT_SERVER_ID, server.getPersistentServerId());
        assertThrows(IllegalStateException.class, server::getServerhostId);
        assertNull(server.getIp());
        assertNull(server.getPort());
        assertEquals(0, server.getPlayerCount());
        assertEquals(0.0, server.getCpuUsage());
        assertEquals("", server.getLastActivity());
    }

    @Test
    void serversAreOrderedByGroupThenNumericalIdThenId() {
        NetworkState snapshot = NetworkState.newBuilder()
                .addServers(buildStateServerOfGroup("00000000-0000-4000-8000-000000000201", GROUP_B_ID, 1))
                .addServers(buildStateServerOfPersistentServer("00000000-0000-4000-8000-000000000202"))
                .addServers(buildStateServerOfGroup("00000000-0000-4000-8000-000000000204", GROUP_A_ID, 2))
                .addServers(buildStateServerOfGroup("00000000-0000-4000-8000-000000000205", GROUP_A_ID, 1))
                .addServers(buildStateServerOfGroup("00000000-0000-4000-8000-000000000203", GROUP_A_ID, 1))
                .build();

        IndexedNetworkState state = IndexedNetworkState.createFromSnapshot(snapshot, NETWORK_ID);
        NetworkContents contents = new NetworkContents(state);

        List<String> expected = List.of(
                "00000000-0000-4000-8000-000000000203",
                "00000000-0000-4000-8000-000000000205",
                "00000000-0000-4000-8000-000000000204",
                "00000000-0000-4000-8000-000000000201",
                "00000000-0000-4000-8000-000000000202"
        );
        assertEquals(expected, listServerIds(contents));
    }

    @Test
    void groupsAreOrderedNewestFirstThenById() {
        NetworkState snapshot = NetworkState.newBuilder()
                .addServerGroups(buildStateServerGroup(GROUP_B_ID, "older", "2026-11-17T09:00:00Z"))
                .addServerGroups(buildStateServerGroup(GROUP_A_ID, "newer", "2026-11-17T09:00:00.5Z"))
                .addServerGroups(buildStateServerGroup("0a000000-0000-4000-8000-000000000300", "newer too", "2026-11-17T09:00:00.5Z"))
                .build();

        IndexedNetworkState state = IndexedNetworkState.createFromSnapshot(snapshot, NETWORK_ID);
        NetworkContents contents = new NetworkContents(state);

        List<String> names = new ArrayList<>();
        for (Group group : contents.listGroups(null)) {
            names.add(group.getName());
        }
        assertEquals(List.of("newer too", "newer", "older"), names);
    }

    @Test
    void timestampsKeepOnlyTheFractionDigitsTheyNeed() {
        StateServer stateServer = buildStateServerOfGroup("00000000-0000-4000-8000-000000000201", GROUP_A_ID, 1).toBuilder()
                .setCreatedAtMicros(1794909600000000L)
                .setUpdatedAtMicros(1794909600000001L)
                .build();
        StateServerMetrics metrics = buildMetrics(stateServer.getId(), 0).toBuilder()
                .setLastActivityNanos(1794916740500000000L)
                .build();
        NetworkState snapshot = NetworkState.newBuilder()
                .addServers(stateServer)
                .addMetrics(metrics)
                .build();

        IndexedNetworkState state = IndexedNetworkState.createFromSnapshot(snapshot, NETWORK_ID);
        NetworkContents contents = new NetworkContents(state);

        Server server = contents.listServers(null).getFirst();
        assertEquals("2026-11-17T10:00:00Z", server.getCreatedAt());
        assertEquals("2026-11-17T10:00:00.000001Z", server.getUpdatedAt());
        assertEquals("2026-11-17T11:59:00.5Z", server.getLastActivity());
    }

    @Test
    void renamingOnlyTheGroupUpdatesItsServersInTheNextView() {
        String serverId = "00000000-0000-4000-8000-000000000201";
        StateServerGroup lobby = buildStateServerGroup(GROUP_A_ID, "lobby", "2026-11-17T09:00:00Z");
        NetworkState snapshot = NetworkState.newBuilder()
                .addServerGroups(lobby)
                .addServers(buildStateServerOfGroup(serverId, GROUP_A_ID, 1))
                .build();
        IndexedNetworkState state = IndexedNetworkState.createFromSnapshot(snapshot, NETWORK_ID);
        NetworkContents before = new NetworkContents(state);
        Server original = before.findServerById(serverId);

        StateBatch rename = StateBatch.newBuilder()
                .setRevision(1)
                .addServerGroups(lobby.toBuilder().setName("hub"))
                .build();
        IndexedNetworkState updated = state.withBatch(rename);
        NetworkContents after = new NetworkContents(updated);

        assertEquals("lobby", original.getGroup().getName());
        assertEquals("hub", after.findServerById(serverId).getGroup().getName());
        assertSame(after.findGroupById(GROUP_A_ID), after.findServerById(serverId).getGroup());
    }

    @Test
    void batchChangesAddsAndDeletesItemsOfEachKind() {
        String changedServerId = "00000000-0000-4000-8000-000000000201";
        String deletedServerId = "00000000-0000-4000-8000-000000000202";
        String newServerId = "00000000-0000-4000-8000-000000000203";
        String deletedPersistentServerId = "0c000000-0000-4000-8000-000000000402";
        String newPersistentServerId = "0c000000-0000-4000-8000-000000000403";
        NetworkState snapshot = NetworkState.newBuilder()
                .setHistoryId(4)
                .setRevision(10)
                .addServers(buildStateServerOfGroup(changedServerId, GROUP_A_ID, 1))
                .addServers(buildStateServerOfGroup(deletedServerId, GROUP_A_ID, 2))
                .addServerGroups(buildStateServerGroup(GROUP_A_ID, "lobby", "2026-11-17T09:00:00Z"))
                .addServerGroups(buildStateServerGroup(GROUP_B_ID, "game", "2026-11-17T09:00:00Z"))
                .addPersistentServers(buildStatePersistentServer(PERSISTENT_SERVER_ID, "survival", "2026-11-17T09:00:00Z"))
                .addPersistentServers(buildStatePersistentServer(deletedPersistentServerId, "archive", "2026-11-17T09:00:00Z"))
                .build();
        StateBatch batch = StateBatch.newBuilder()
                .setHistoryId(4)
                .setBaseRevision(10)
                .setRevision(12)
                .addServers(buildStateServerOfGroup(changedServerId, GROUP_A_ID, 7))
                .addServers(buildStateServerOfGroup(newServerId, GROUP_A_ID, 3))
                .addDeletedServerIds(toUuidBytes(deletedServerId))
                .addServerGroups(buildStateServerGroup(GROUP_A_ID, "lobby renamed", "2026-11-17T09:00:00Z"))
                .addServerGroups(buildStateServerGroup("0d000000-0000-4000-8000-000000000303", "new group", "2026-11-17T08:00:00Z"))
                .addDeletedServerGroupIds(toUuidBytes(GROUP_B_ID))
                .addPersistentServers(buildStatePersistentServer(PERSISTENT_SERVER_ID, "survival renamed", "2026-11-17T09:00:00Z"))
                .addPersistentServers(buildStatePersistentServer(newPersistentServerId, "creative", "2026-11-17T09:00:00Z"))
                .addDeletedPersistentServerIds(toUuidBytes(deletedPersistentServerId))
                .build();
        IndexedNetworkState indexedState = IndexedNetworkState.createFromSnapshot(snapshot, NETWORK_ID);

        IndexedNetworkState updated = indexedState.withBatch(batch);
        NetworkContents original = new NetworkContents(indexedState);
        NetworkContents contents = new NetworkContents(updated);

        assertEquals(new StateRevision(4, 10), indexedState.revision());
        assertEquals("lobby", original.findGroupById(GROUP_A_ID).getName());
        assertEquals(new StateRevision(4, 12), updated.revision());
        assertEquals(List.of(newServerId, changedServerId), listServerIds(contents));
        Server changedServer = contents.findServerById(changedServerId);
        assertEquals(7, changedServer.getNumericalId());
        assertEquals("lobby renamed", changedServer.getGroup().getName());
        assertEquals("lobby renamed", contents.findGroupById(GROUP_A_ID).getName());
        assertEquals("new group", contents.findGroupByName("new group").getName());
        assertNull(contents.findGroupById(GROUP_B_ID));
        assertEquals("survival renamed", contents.findPersistentServerById(PERSISTENT_SERVER_ID).getName());
        assertEquals("creative", contents.findPersistentServerById(newPersistentServerId).getName());
        assertNull(contents.findPersistentServerById(deletedPersistentServerId));
    }

    @Test
    void checksumIsTheXorOfTheStoredContentHashesAfterABatchToo() {
        String changedServerId = "00000000-0000-4000-8000-000000000201";
        String deletedServerId = "00000000-0000-4000-8000-000000000202";
        StateServer changedServer = buildStateServerOfGroup(changedServerId, GROUP_A_ID, 1).toBuilder()
                .setContentHash(0x0100)
                .build();
        StateServer deletedServer = buildStateServerOfGroup(deletedServerId, GROUP_A_ID, 2).toBuilder()
                .setContentHash(0x0200)
                .build();
        StateServerGroup group = buildStateServerGroup(GROUP_A_ID, "lobby", "2026-11-17T09:00:00Z").toBuilder()
                .setContentHash(0x0400)
                .build();
        StatePersistentServer persistentServer = buildStatePersistentServer(PERSISTENT_SERVER_ID, "survival", "2026-11-17T09:00:00Z").toBuilder()
                .setContentHash(0x8000_0000_0000_0000L)
                .build();
        NetworkState snapshot = NetworkState.newBuilder()
                .setHistoryId(4)
                .setRevision(10)
                .addServers(changedServer)
                .addServers(deletedServer)
                .addServerGroups(group)
                .addPersistentServers(persistentServer)
                .build();
        StateBatch batch = StateBatch.newBuilder()
                .setHistoryId(4)
                .setBaseRevision(10)
                .setRevision(11)
                .addServers(changedServer.toBuilder().setNumericalId(7).setContentHash(0x0101).build())
                .addDeletedServerIds(toUuidBytes(deletedServerId))
                .build();
        IndexedNetworkState indexedState = IndexedNetworkState.createFromSnapshot(snapshot, NETWORK_ID);
        assertEquals(0x8000_0000_0000_0700L, indexedState.computeChecksum());

        IndexedNetworkState updated = indexedState.withBatch(batch);

        assertEquals(0x8000_0000_0000_0501L, updated.computeChecksum());
        assertEquals(0x8000_0000_0000_0700L, indexedState.computeChecksum());
    }

    @Test
    void newMetricsReplaceAllOldMetrics() {
        StateServer serverWithOldMetrics = buildStateServerOfGroup("00000000-0000-4000-8000-000000000201", GROUP_A_ID, 1);
        StateServer serverWithNewMetrics = buildStateServerOfGroup("00000000-0000-4000-8000-000000000202", GROUP_A_ID, 2);
        NetworkState snapshot = NetworkState.newBuilder()
                .addServers(serverWithOldMetrics)
                .addServers(serverWithNewMetrics)
                .addMetrics(buildMetrics(serverWithOldMetrics.getId(), 5))
                .build();
        IndexedNetworkState indexedState = IndexedNetworkState.createFromSnapshot(snapshot, NETWORK_ID);

        IndexedNetworkState updated = indexedState.withMetrics(List.of(buildMetrics(serverWithNewMetrics.getId(), 8)));
        NetworkContents original = new NetworkContents(indexedState);
        NetworkContents after = new NetworkContents(updated);

        List<Server> servers = after.listServers(null);
        assertEquals(5, original.listServers(null).getFirst().getPlayerCount());

        assertEquals(0, servers.get(0).getPlayerCount());
        assertEquals("", servers.get(0).getLastActivity());
        assertEquals(8, servers.get(1).getPlayerCount());
    }

    @Test
    void persistentServerCountsThePlayersOfItsAvailableAndIngameServers() {
        StateServer available = buildStateServerOfPersistentServer("00000000-0000-4000-8000-000000000201");
        StateServer ingame = buildStateServerOfPersistentServer("00000000-0000-4000-8000-000000000202").toBuilder()
                .setState("INGAME")
                .build();
        StateServer starting = buildStateServerOfPersistentServer("00000000-0000-4000-8000-000000000203").toBuilder()
                .setState("STARTING")
                .build();
        NetworkState snapshot = NetworkState.newBuilder()
                .addServers(available)
                .addServers(ingame)
                .addServers(starting)
                .addPersistentServers(buildStatePersistentServer(PERSISTENT_SERVER_ID, "survival", "2026-11-17T09:00:00Z"))
                .addMetrics(buildMetrics(available.getId(), 3))
                .addMetrics(buildMetrics(ingame.getId(), 4))
                .addMetrics(buildMetrics(starting.getId(), 5))
                .build();

        IndexedNetworkState indexedState = IndexedNetworkState.createFromSnapshot(snapshot, NETWORK_ID);
        NetworkContents before = new NetworkContents(indexedState);
        IndexedNetworkState updated = indexedState.withMetrics(List.of(buildMetrics(available.getId(), 1)));
        NetworkContents after = new NetworkContents(updated);

        assertEquals(7, before.findPersistentServerById(PERSISTENT_SERVER_ID).getPlayerCount());
        PersistentServer persistent = after.findPersistentServerById(PERSISTENT_SERVER_ID);
        assertEquals(1, persistent.getPlayerCount());
        assertSame(persistent, after.listServers(null).getFirst().getPersistentServer());
    }

    @Test
    void unreadableJsonIsRefused() {
        StateServerGroup unreadableStateServerGroup = buildStateServerGroup(GROUP_A_ID, "lobby", "2026-11-17T09:00:00Z").toBuilder()
                .setScalingJson(ByteString.copyFromUtf8("{not json"))
                .build();
        NetworkState snapshot = NetworkState.newBuilder()
                .addServerGroups(unreadableStateServerGroup)
                .build();

        assertThrows(RuntimeException.class, () -> IndexedNetworkState.createFromSnapshot(snapshot, NETWORK_ID));
    }

    private static StateServer buildStateServerOfGroup(String id, String groupId, int numericalId) {
        return StateServer.newBuilder()
                .setId(toUuidBytes(id))
                .setServerGroupId(toUuidBytes(groupId))
                .setNumericalId(numericalId)
                .setState("AVAILABLE")
                .setPropertiesJson(ByteString.copyFromUtf8("{}"))
                .build();
    }

    private static StateServer buildStateServerOfPersistentServer(String id) {
        return StateServer.newBuilder()
                .setId(toUuidBytes(id))
                .setPersistentServerId(toUuidBytes(PERSISTENT_SERVER_ID))
                .setNumericalId(1)
                .setState("AVAILABLE")
                .setPropertiesJson(ByteString.copyFromUtf8("{}"))
                .build();
    }

    private static StateServerMetrics buildMetrics(ByteString serverId, int playerCount) {
        return StateServerMetrics.newBuilder()
                .setServerId(serverId)
                .setPlayerCount(playerCount)
                .build();
    }

    private static List<String> listServerIds(NetworkContents contents) {
        return contents.listServers(null).stream().map(Server::getServerId).toList();
    }
}
