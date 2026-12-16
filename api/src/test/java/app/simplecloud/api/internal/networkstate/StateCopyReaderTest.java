package app.simplecloud.api.internal.networkstate;

import app.simplecloud.api.group.Group;
import app.simplecloud.api.group.GroupQuery;
import app.simplecloud.api.group.GroupServerType;
import app.simplecloud.api.group.SourceType;
import app.simplecloud.api.persistentserver.PersistentServer;
import app.simplecloud.api.persistentserver.PersistentServerQuery;
import app.simplecloud.api.server.Server;
import app.simplecloud.api.server.ServerQuery;
import app.simplecloud.api.server.ServerState;
import build.buf.gen.simplecloud.controller.v2.StateServerMetrics;
import com.google.protobuf.ByteString;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static app.simplecloud.api.internal.networkstate.StateFixtures.NETWORK_ID;
import static app.simplecloud.api.internal.networkstate.StateFixtures.group;
import static app.simplecloud.api.internal.networkstate.StateFixtures.idBytes;
import static app.simplecloud.api.internal.networkstate.StateFixtures.persistentServer;
import static app.simplecloud.api.internal.networkstate.StateFixtures.server;
import static app.simplecloud.api.internal.networkstate.StateFixtures.snapshot;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class StateCopyReaderTest {

    private static final String LOBBY_ID = "0b6e2c4a-7d1f-4e3b-9a5c-2f8d6e1b3c7a";
    private static final String PROXY_ID = "ff6e2c4a-7d1f-4e3b-9a5c-2f8d6e1b3c7a";
    private static final String SURVIVAL_ID = "5d0c1a2b-3c4d-4e5f-8a9b-0c1d2e3f4a5b";
    private static final String HOST_ID = "9e8d7c6b-5a49-4382-a716-1f2e3d4c5b6a";
    private static final String LOBBY_1 = "11111111-1111-4111-8111-111111111111";
    private static final String LOBBY_2 = "22222222-2222-4222-8222-222222222222";
    private static final String PROXY_1 = "33333333-3333-4333-8333-333333333333";
    private static final String SURVIVAL_1 = "44444444-4444-4444-8444-444444444444";

    private final StateCopyReader reader = new StateCopyReader(StateCopy.fromSnapshot(snapshot(9)
            .addServerGroups(group(LOBBY_ID, "Lobby").addTags("hub").setCreatedAtMicros(2))
            .addServerGroups(group(PROXY_ID, "Proxy").setType("PROXY").addTags("edge").setCreatedAtMicros(3))
            .addPersistentServers(persistentServer(SURVIVAL_ID, "Survival").addTags("hub").setServerhostId(idBytes(HOST_ID)))
            .addServers(server(LOBBY_2, LOBBY_ID, 2).setState("INGAME"))
            .addServers(server(LOBBY_1, LOBBY_ID, 1)
                    .setServerhostId(idBytes(HOST_ID))
                    .setIp("10.0.0.5")
                    .setPort(25566)
                    .setPropertiesJson(ByteString.copyFromUtf8("{\"slots\":3}"))
                    .setCreatedAtMicros(1_700_000_000_123_400L))
            .addServers(server(PROXY_1, PROXY_ID, 1))
            .addServers(server(SURVIVAL_1, LOBBY_ID, 1).clearServerGroupId().setPersistentServerId(idBytes(SURVIVAL_ID)))
            .addMetrics(StateServerMetrics.newBuilder()
                    .setServerId(idBytes(LOBBY_1))
                    .setPlayerCount(4)
                    .setCpuUsage(12.5)
                    .setLastActivityNanos(1_700_000_000_500_000_000L))
            .addMetrics(StateServerMetrics.newBuilder().setServerId(idBytes(SURVIVAL_1)).setPlayerCount(6))
            .build(), 0), NETWORK_ID);

    @Test
    void buildsServersAsTheHttpApiListsThem() {
        Server server = reader.findServer(LOBBY_1).orElseThrow();

        assertEquals(LOBBY_1, server.getServerId());
        assertEquals(NETWORK_ID, server.getNetworkId());
        assertEquals(LOBBY_ID, server.getServerGroupId());
        assertEquals(HOST_ID, server.getServerhostId());
        assertEquals(1, server.getNumericalId());
        assertEquals(ServerState.AVAILABLE, server.getState());
        assertEquals("10.0.0.5", server.getIp());
        assertEquals(25566, server.getPort());
        assertEquals(Map.of("slots", 3.0), server.getProperties());
        assertEquals(4, server.getPlayerCount());
        assertEquals(12.5, server.getCpuUsage());
        assertEquals("2023-11-14T22:13:20.5Z", server.getLastActivity());
        assertEquals("2023-11-14T22:13:20.1234Z", server.getCreatedAt());
        assertEquals("Lobby", server.getGroup().getName());
        assertEquals(List.of("hub"), server.getGroup().getTags());
        assertEquals(SourceType.IMAGE, server.getGroup().getSource().getType());
        assertNull(server.getPersistentServer());
    }

    @Test
    void reportsNoActivityForServersWithoutFreshMetrics() {
        Server server = reader.findServer(LOBBY_2).orElseThrow();

        assertEquals(0, server.getPlayerCount());
        assertEquals("", server.getLastActivity());
    }

    @Test
    void listsServersInTheControllersDefaultOrder() {
        // By server group ID, servers without a group last, then by numerical ID.
        assertEquals(List.of(LOBBY_1, LOBBY_2, PROXY_1, SURVIVAL_1), serverIds(reader.listServers(null)));
    }

    @Test
    void sortsServersByTheChosenField() {
        ServerQuery query = ServerQuery.create().sortBy("numerical_id").sortOrder("desc");

        assertEquals(List.of(LOBBY_2, LOBBY_1, PROXY_1, SURVIVAL_1), serverIds(reader.listServers(query)));
    }

    @Test
    void matchesServerNamesAndTagsOnGroupsAndPersistentServers() {
        assertEquals(List.of(SURVIVAL_1), serverIds(reader.listServers(ServerQuery.create().filterByServerGroupName("Survival"))));
        assertEquals(List.of(LOBBY_1, LOBBY_2, SURVIVAL_1),
                serverIds(reader.listServers(ServerQuery.create().filterByServerGroupTags("hub"))));
    }

    @Test
    void filtersServersLikeTheController() {
        assertEquals(List.of(LOBBY_2), serverIds(reader.listServers(ServerQuery.create().filterByState(ServerState.INGAME))));
        assertEquals(List.of(PROXY_1),
                serverIds(reader.listServers(ServerQuery.create().filterByServerGroupType(GroupServerType.PROXY))));
        assertEquals(List.of(LOBBY_1),
                serverIds(reader.listServers(ServerQuery.create().filterByServerGroupName("Lobby").filterByNumericalId(1))));
        assertEquals(List.of(LOBBY_1), serverIds(reader.listServers(ServerQuery.create().filterByServerhostId(HOST_ID))));
        assertEquals(List.of(SURVIVAL_1),
                serverIds(reader.listServers(ServerQuery.create().filterByPersistentServerId(SURVIVAL_ID))));
    }

    @Test
    void leavesQueriesTheControllerWouldRejectToHttp() {
        assertFalse(reader.canAnswer(ServerQuery.create().filterByServerGroupId("lobby")));
        assertFalse(reader.canAnswer(ServerQuery.create().sortBy("name")));
        assertFalse(reader.canAnswer(GroupQuery.create().limit(0)));
        assertFalse(reader.canAnswer(PersistentServerQuery.create().filterByServerhostId("host")));
        assertTrue(reader.canAnswer(ServerQuery.create().filterByServerGroupId(LOBBY_ID).sortBy("state")));
    }

    @Test
    void listsGroupsNewestFirst() {
        List<Group> groups = reader.listGroups(null);

        assertEquals(List.of("Proxy", "Lobby"), groups.stream().map(Group::getName).toList());
        assertEquals(List.of("Proxy"), reader.listGroups(GroupQuery.create().limit(1)).stream().map(Group::getName).toList());
        assertEquals(List.of("Lobby"), reader.listGroups(GroupQuery.create().filterByTag("hub")).stream().map(Group::getName).toList());
        assertEquals(List.of("Proxy"),
                reader.listGroups(GroupQuery.create().filterByType(GroupServerType.PROXY)).stream().map(Group::getName).toList());
    }

    @Test
    void buildsGroupsWithTheirConfigs() {
        Group group = reader.findGroupByName("Lobby").orElseThrow();

        assertEquals(LOBBY_ID, group.getServerGroupId());
        assertEquals(50, group.getMaxPlayers());
        assertTrue(group.isActive());
        assertEquals(3, group.getScaling().getMaxServers());
        assertEquals("hi", group.getProperties().get("motd"));
        assertTrue(reader.findGroupById(PROXY_ID).isPresent());
        assertFalse(reader.findGroupByName("lobby").isPresent());
    }

    @Test
    void countsPersistentServerPlayersOnAvailableAndInGameServers() {
        PersistentServer persistentServer = reader.findPersistentServerByName("Survival").orElseThrow();

        assertEquals(6, persistentServer.getPlayerCount());
        assertEquals(HOST_ID, persistentServer.getServerhostId());
        assertEquals(List.of(SURVIVAL_ID),
                reader.listPersistentServers(PersistentServerQuery.create().filterByServerhostId(HOST_ID)).stream()
                        .map(PersistentServer::getPersistentServerId)
                        .toList());
        assertTrue(reader.listPersistentServers(PersistentServerQuery.create().filterByActive(false)).isEmpty());
    }

    @Test
    void embedsThePersistentServerInItsServers() {
        Server server = reader.findServer(SURVIVAL_1).orElseThrow();

        assertEquals("Survival", server.getPersistentServer().getName());
        assertNull(server.getGroup());
    }

    private static List<String> serverIds(List<Server> servers) {
        return servers.stream().map(Server::getServerId).toList();
    }
}
