package app.simplecloud.api.internal.networkcopy;

import app.simplecloud.api.group.Group;
import app.simplecloud.api.group.GroupQuery;
import app.simplecloud.api.group.GroupServerType;
import app.simplecloud.api.internal.query.GroupFilters;
import app.simplecloud.api.internal.query.PersistentServerFilters;
import app.simplecloud.api.internal.query.ServerFilters;
import app.simplecloud.api.persistentserver.PersistentServer;
import app.simplecloud.api.persistentserver.PersistentServerQuery;
import app.simplecloud.api.server.Server;
import app.simplecloud.api.server.ServerQuery;
import app.simplecloud.api.server.ServerState;
import build.buf.gen.simplecloud.controller.v2.NetworkState;
import build.buf.gen.simplecloud.controller.v2.StateServer;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;

import static app.simplecloud.api.internal.networkcopy.StateMessages.buildStatePersistentServer;
import static app.simplecloud.api.internal.networkcopy.StateMessages.buildStateServerGroup;
import static app.simplecloud.api.internal.networkcopy.StateMessages.toUuidBytes;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class NetworkContentsTest {

    private static final String NETWORK_ID = "0d000000-0000-4000-8000-000000000001";
    private static final String HOST_1 = "0e000000-0000-4000-8000-000000000011";
    private static final String HOST_2 = "0e000000-0000-4000-8000-000000000012";

    private static final String LOBBY = "0a000000-0000-4000-8000-000000000301";
    private static final String GAME = "0b000000-0000-4000-8000-000000000302";
    private static final String PROXY = "0c000000-0000-4000-8000-000000000303";
    private static final String SURVIVAL = "0d000000-0000-4000-8000-000000000401";
    private static final String LOBBY_PERSISTENT = "0d000000-0000-4000-8000-000000000402";

    private static final String LOBBY_1 = "0a000000-0000-4000-8000-000000000201";
    private static final String LOBBY_2 = "00000000-0000-4000-8000-000000000202";
    private static final String GAME_1 = "00000000-0000-4000-8000-000000000203";
    private static final String PROXY_1 = "00000000-0000-4000-8000-000000000204";
    private static final String SURVIVAL_1 = "00000000-0000-4000-8000-000000000205";
    private static final String LOBBY_PERSISTENT_1 = "00000000-0000-4000-8000-000000000206";

    private static final List<String> ALL_SERVERS = List.of(LOBBY_1, LOBBY_2, GAME_1, PROXY_1, SURVIVAL_1, LOBBY_PERSISTENT_1);

    private static final NetworkContents CONTENTS = buildContents();

    // A group and a persistent server share the name "lobby" and the tag "hub".
    private static NetworkContents buildContents() {
        NetworkState snapshot = NetworkState.newBuilder()
                .setHistoryId(1)
                .setRevision(1)
                .addServers(buildServer(LOBBY_1, 1, ServerState.INGAME, "10:00:01", "10:01:00")
                        .setServerGroupId(toUuidBytes(LOBBY)).setServerhostId(toUuidBytes(HOST_1)))
                .addServers(buildServer(LOBBY_2, 2, ServerState.AVAILABLE, "10:00:00", "10:05:00")
                        .setServerGroupId(toUuidBytes(LOBBY)).setServerhostId(toUuidBytes(HOST_1)))
                .addServers(buildServer(GAME_1, 1, ServerState.AVAILABLE, "10:00:00.500001", "10:04:00")
                        .setServerGroupId(toUuidBytes(GAME)).setServerhostId(toUuidBytes(HOST_2)))
                .addServers(buildServer(PROXY_1, 1, ServerState.STARTING, "10:00:00", "10:03:00")
                        .setServerGroupId(toUuidBytes(PROXY)))
                .addServers(buildServer(SURVIVAL_1, 1, ServerState.AVAILABLE, "10:00:02", "10:00:02")
                        .setPersistentServerId(toUuidBytes(SURVIVAL)).setServerhostId(toUuidBytes(HOST_1)))
                .addServers(buildServer(LOBBY_PERSISTENT_1, 1, ServerState.INGAME, "09:59:00", "10:06:00")
                        .setPersistentServerId(toUuidBytes(LOBBY_PERSISTENT)))
                .addServerGroups(buildStateServerGroup(PROXY, "proxy", "2026-11-17T09:30:00Z").toBuilder()
                        .setType("PROXY"))
                .addServerGroups(buildStateServerGroup(LOBBY, "lobby", "2026-11-17T09:20:00Z").toBuilder()
                        .addTags("main").addTags("hub"))
                .addServerGroups(buildStateServerGroup(GAME, "game", "2026-11-17T09:10:00Z").toBuilder()
                        .addTags("minigame"))
                .addPersistentServers(buildStatePersistentServer(LOBBY_PERSISTENT, "lobby", "2026-11-17T09:20:00Z").toBuilder()
                        .setType("PROXY").setActive(false).addTags("hub"))
                .addPersistentServers(buildStatePersistentServer(SURVIVAL, "survival", "2026-11-17T09:10:00Z").toBuilder()
                        .setActive(true).setServerhostId(toUuidBytes(HOST_1)).addTags("main"))
                .build();
        IndexedNetworkState state = IndexedNetworkState.createFromSnapshot(snapshot, NETWORK_ID);
        return new NetworkContents(state);
    }

    @Test
    void contentsIncludeOnlyChangesUpToTheirRevisionInTheSameHistory() {
        assertTrue(CONTENTS.includes(new StateRevision(1, 0)));
        assertTrue(CONTENTS.includes(new StateRevision(1, 1)));
        assertFalse(CONTENTS.includes(new StateRevision(1, 2)));
        assertFalse(CONTENTS.includes(new StateRevision(2, 1)));
    }

    @Test
    void revisionsAreUnsigned() {
        NetworkState snapshot = NetworkState.newBuilder().setHistoryId(1).setRevision(Long.MIN_VALUE).build();
        IndexedNetworkState state = IndexedNetworkState.createFromSnapshot(snapshot, NETWORK_ID);
        NetworkContents newer = new NetworkContents(state);

        assertTrue(newer.includes(new StateRevision(1, 1)));
        assertFalse(CONTENTS.includes(new StateRevision(1, Long.MIN_VALUE)));
    }

    @Test
    void serverFiltersMatchTheServerItsGroupOrItsPersistentServer() {
        assertEquals(List.of(LOBBY_1, LOBBY_2, GAME_1, SURVIVAL_1, LOBBY_PERSISTENT_1),
                listServerIds(ServerQuery.create().filterByState(ServerState.AVAILABLE, ServerState.INGAME)));
        assertEquals(List.of(LOBBY_1, LOBBY_2, LOBBY_PERSISTENT_1), listServerIds(ServerQuery.create().filterByServerGroupName("lobby")));
        assertEquals(List.of(LOBBY_1, LOBBY_2, GAME_1, LOBBY_PERSISTENT_1), listServerIds(ServerQuery.create().filterByServerGroupName("lobby", "game")));
        assertEquals(List.of(PROXY_1, LOBBY_PERSISTENT_1), listServerIds(ServerQuery.create().filterByServerGroupType(GroupServerType.PROXY)));
        assertEquals(List.of(LOBBY_1, LOBBY_2, LOBBY_PERSISTENT_1), listServerIds(ServerQuery.create().filterByServerGroupTags("hub")));
        assertEquals(List.of(GAME_1), listServerIds(ServerQuery.create().filterByServerGroupTags("minigame", "nothing")));
        assertEquals(List.of(GAME_1, PROXY_1), listServerIds(ServerQuery.create().filterByServerGroupId(GAME, PROXY)));
        assertEquals(List.of(SURVIVAL_1), listServerIds(ServerQuery.create().filterByPersistentServerId(SURVIVAL)));
        assertEquals(List.of(LOBBY_1, LOBBY_2, SURVIVAL_1), listServerIds(ServerQuery.create().filterByServerhostId(HOST_1)));
    }

    @Test
    void serverFiltersCombine() {
        ServerQuery availableMainServers = ServerQuery.create()
                .filterByState(ServerState.AVAILABLE)
                .filterByServerGroupType(GroupServerType.SERVER)
                .filterByServerGroupTags("main");

        assertEquals(List.of(LOBBY_2, SURVIVAL_1), listServerIds(availableMainServers));
        assertEquals(List.of(LOBBY_2), listServerIds(ServerQuery.create().filterByServerGroupName("lobby").filterByNumericalId(2)));
        assertEquals(List.of(), listServerIds(ServerQuery.create().filterByServerGroupName("lobby").filterByNumericalId(9)));
    }

    @Test
    void namesCompareExactly() {
        assertEquals(List.of(), listServerIds(ServerQuery.create().filterByServerGroupName("Lobby")));
        assertNull(CONTENTS.findGroupByName("Game"));
        assertNull(CONTENTS.findPersistentServerByName("Survival"));
    }

    @Test
    void anEmptyFilterListFiltersNothing() {
        assertEquals(ALL_SERVERS, listServerIds(ServerQuery.create().filterByServerGroupName().filterByServerGroupTags()));
        assertEquals(ALL_SERVERS, listServerIds(ServerQuery.create().filterByServerGroupId().filterByState()));
        assertEquals(List.of(LOBBY_PERSISTENT, SURVIVAL), listPersistentServerIds(PersistentServerQuery.create().filterByTags()));
    }

    @Test
    void idFiltersIgnoreCase() {
        assertEquals(List.of(GAME_1), listServerIds(ServerQuery.create().filterByServerGroupId(GAME.toUpperCase())));
        assertEquals(List.of(SURVIVAL_1), listServerIds(ServerQuery.create().filterByPersistentServerId(SURVIVAL.toUpperCase())));
        assertEquals(List.of(LOBBY_1, LOBBY_2, SURVIVAL_1), listServerIds(ServerQuery.create().filterByServerhostId(HOST_1.toUpperCase())));
        assertEquals(List.of(SURVIVAL), listPersistentServerIds(PersistentServerQuery.create().filterByServerhostId(HOST_1.toUpperCase())));
    }

    @Test
    void serverSortKeepsTiesInTheDefaultOrder() {
        assertEquals(List.of(LOBBY_2, LOBBY_1, GAME_1, PROXY_1, SURVIVAL_1, LOBBY_PERSISTENT_1),
                listServerIds(ServerQuery.create().sortBy("numerical_id").sortOrder("desc")));
        assertEquals(List.of(LOBBY_2, GAME_1, SURVIVAL_1, LOBBY_1, LOBBY_PERSISTENT_1, PROXY_1),
                listServerIds(ServerQuery.create().sortBy("state")));
    }

    // As texts, GAME_1's created_at would sort before LOBBY_2's.
    @Test
    void timeSortComparesTimesNotTexts() {
        assertEquals(List.of(LOBBY_PERSISTENT_1, LOBBY_2, PROXY_1, GAME_1, LOBBY_1, SURVIVAL_1),
                listServerIds(ServerQuery.create().sortBy("created_at")));
        assertEquals(List.of(LOBBY_PERSISTENT_1, LOBBY_2, GAME_1, PROXY_1, LOBBY_1, SURVIVAL_1),
                listServerIds(ServerQuery.create().sortBy("updated_at").sortOrder("desc")));
    }

    @Test
    void aSortOrderAloneKeepsTheDefaultOrder() {
        assertEquals(ALL_SERVERS, listServerIds(ServerQuery.create().sortOrder("desc")));
    }

    @Test
    void groupsMatchTypeAndTagUpToTheLimit() {
        assertEquals(List.of(LOBBY, GAME), listGroupIds(GroupQuery.create().filterByType(GroupServerType.SERVER)));
        assertEquals(List.of(LOBBY), listGroupIds(GroupQuery.create().filterByTag("hub")));
        assertEquals(List.of(), listGroupIds(GroupQuery.create().filterByTag("nothing")));
        assertEquals(List.of(PROXY, LOBBY), listGroupIds(GroupQuery.create().limit(2)));
    }

    @Test
    void persistentServersMatchActiveServerhostAndTagsUpToTheLimit() {
        assertEquals(List.of(SURVIVAL), listPersistentServerIds(PersistentServerQuery.create().filterByActive(true)));
        assertEquals(List.of(LOBBY_PERSISTENT), listPersistentServerIds(PersistentServerQuery.create().filterByActive(false)));
        assertEquals(List.of(SURVIVAL), listPersistentServerIds(PersistentServerQuery.create().filterByServerhostId(HOST_1)));
        assertEquals(List.of(LOBBY_PERSISTENT, SURVIVAL), listPersistentServerIds(PersistentServerQuery.create().filterByTags("hub", "main")));
        assertEquals(List.of(LOBBY_PERSISTENT), listPersistentServerIds(PersistentServerQuery.create().limit(1)));
        assertEquals(List.of(), listPersistentServerIds(PersistentServerQuery.create().filterByTags("nothing").limit(1)));
    }

    @Test
    void listsCannotBeChangedWithOrWithoutAQuery() {
        assertThrows(UnsupportedOperationException.class, CONTENTS.listServers(null)::clear);
        assertThrows(UnsupportedOperationException.class, CONTENTS.listServers(ServerFilters.copyOf(ServerQuery.create()))::clear);
        assertThrows(UnsupportedOperationException.class, CONTENTS.listGroups(null)::clear);
        assertThrows(UnsupportedOperationException.class, CONTENTS.listGroups(GroupFilters.copyOf(GroupQuery.create()))::clear);
        assertThrows(UnsupportedOperationException.class, CONTENTS.listPersistentServers(null)::clear);
        assertThrows(UnsupportedOperationException.class, CONTENTS.listPersistentServers(PersistentServerFilters.copyOf(PersistentServerQuery.create()))::clear);
    }

    @Test
    void serverByIdMatchesOnlyTheExactIdText() {
        assertEquals(LOBBY_1, CONTENTS.findServerById(LOBBY_1).getServerId());
        assertNull(CONTENTS.findServerById(LOBBY_1.toUpperCase()));
    }

    @Test
    void numericalIdLookupReturnsTheFirstMatchByGroupOrPersistentServerName() {
        assertEquals(LOBBY_1, CONTENTS.findServerByNumericalId("lobby", 1).getServerId());
        assertEquals(LOBBY_2, CONTENTS.findServerByNumericalId("lobby", 2).getServerId());
        assertEquals(SURVIVAL_1, CONTENTS.findServerByNumericalId("survival", 1).getServerId());
        assertNull(CONTENTS.findServerByNumericalId("Lobby", 1));
        assertNull(CONTENTS.findServerByNumericalId("lobby", 9));
    }

    @Test
    void groupIsFoundByIdAndByName() {
        assertEquals(GAME, CONTENTS.findGroupById(GAME).getServerGroupId());
        assertEquals(GAME, CONTENTS.findGroupByName("game").getServerGroupId());
    }

    @Test
    void persistentServerIsFoundByIdAndByName() {
        assertEquals(SURVIVAL, CONTENTS.findPersistentServerById(SURVIVAL).getPersistentServerId());
        assertEquals(SURVIVAL, CONTENTS.findPersistentServerByName("survival").getPersistentServerId());
    }

    private static StateServer.Builder buildServer(String id, int numericalId, ServerState state, String createdAt, String updatedAt) {
        return StateServer.newBuilder()
                .setId(toUuidBytes(id))
                .setNumericalId(numericalId)
                .setState(state.name())
                .setCreatedAtMicros(toMicros(createdAt))
                .setUpdatedAtMicros(toMicros(updatedAt));
    }

    private static long toMicros(String time) {
        return ChronoUnit.MICROS.between(Instant.EPOCH, Instant.parse("2026-11-17T" + time + "Z"));
    }

    private static List<String> listServerIds(ServerQuery query) {
        return CONTENTS.listServers(ServerFilters.copyOf(query)).stream().map(Server::getServerId).toList();
    }

    private static List<String> listGroupIds(GroupQuery query) {
        return CONTENTS.listGroups(GroupFilters.copyOf(query)).stream().map(Group::getServerGroupId).toList();
    }

    private static List<String> listPersistentServerIds(PersistentServerQuery query) {
        return CONTENTS.listPersistentServers(PersistentServerFilters.copyOf(query)).stream().map(PersistentServer::getPersistentServerId).toList();
    }
}
