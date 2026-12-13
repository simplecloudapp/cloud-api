package app.simplecloud.api.internal.networkcopy;

import app.simplecloud.api.group.GroupQuery;
import app.simplecloud.api.group.GroupServerType;
import app.simplecloud.api.persistentserver.PersistentServerQuery;
import app.simplecloud.api.server.ServerQuery;
import app.simplecloud.api.server.ServerState;
import app.simplecloud.api.web.models.ModelsPersistentServerSummary;
import app.simplecloud.api.web.models.ModelsServerGroupSummary;
import app.simplecloud.api.web.models.ModelsServerSummary;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class NetworkContentsTest {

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

    // A group and a persistent server share the name "lobby" and the tag "hub".
    private static final NetworkContents CONTENTS = new NetworkContents(1, 1,
            List.of(
                    buildServerSummary(LOBBY_1, LOBBY, null, 1, ServerState.INGAME, HOST_1, "2026-11-17T10:00:01Z", "2026-11-17T10:01:00Z"),
                    buildServerSummary(LOBBY_2, LOBBY, null, 2, ServerState.AVAILABLE, HOST_1, "2026-11-17T10:00:00Z", "2026-11-17T10:05:00Z"),
                    buildServerSummary(GAME_1, GAME, null, 1, ServerState.AVAILABLE, HOST_2, "2026-11-17T10:00:00.500001Z", "2026-11-17T10:04:00Z"),
                    buildServerSummary(PROXY_1, PROXY, null, 1, ServerState.STARTING, null, "2026-11-17T10:00:00Z", "2026-11-17T10:03:00Z"),
                    buildServerSummary(SURVIVAL_1, null, SURVIVAL, 1, ServerState.AVAILABLE, HOST_1, "2026-11-17T10:00:02Z", "2026-11-17T10:00:02Z"),
                    buildServerSummary(LOBBY_PERSISTENT_1, null, LOBBY_PERSISTENT, 1, ServerState.INGAME, null, "2026-11-17T09:59:00Z", "2026-11-17T10:06:00Z")
            ),
            List.of(
                    buildGroupSummary(PROXY, "proxy", "PROXY"),
                    buildGroupSummary(LOBBY, "lobby", "SERVER", "main", "hub"),
                    buildGroupSummary(GAME, "game", "SERVER", "minigame")
            ),
            List.of(
                    buildPersistentServerSummary(LOBBY_PERSISTENT, "lobby", "PROXY", false, null, "hub"),
                    buildPersistentServerSummary(SURVIVAL, "survival", "SERVER", true, HOST_1, "main")
            ));

    @Test
    void contentsIncludeOnlyChangesUpToTheirRevisionInTheSameHistory() {
        assertTrue(CONTENTS.includes(new StateRevision(1, 0)));
        assertTrue(CONTENTS.includes(new StateRevision(1, 1)));
        assertFalse(CONTENTS.includes(new StateRevision(1, 2)));
        assertFalse(CONTENTS.includes(new StateRevision(2, 1)));
    }

    @Test
    void revisionsAreUnsigned() {
        NetworkContents newer = new NetworkContents(1, Long.MIN_VALUE, List.of(), List.of(), List.of());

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
        assertNull(CONTENTS.findGroupSummaryByName("Game"));
        assertNull(CONTENTS.findPersistentServerSummaryByName("Survival"));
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
        List<ModelsServerSummary> allServerSummaries = CONTENTS.listServerSummaries(null);
        List<ModelsServerSummary> queriedServerSummaries = CONTENTS.listServerSummaries(ServerQuery.create());
        List<ModelsServerGroupSummary> allGroupSummaries = CONTENTS.listGroupSummaries(null);
        List<ModelsServerGroupSummary> queriedGroupSummaries = CONTENTS.listGroupSummaries(GroupQuery.create());
        List<ModelsPersistentServerSummary> allPersistentServerSummaries = CONTENTS.listPersistentServerSummaries(null);
        List<ModelsPersistentServerSummary> queriedPersistentServerSummaries = CONTENTS.listPersistentServerSummaries(PersistentServerQuery.create());

        assertThrows(UnsupportedOperationException.class, allServerSummaries::clear);
        assertThrows(UnsupportedOperationException.class, queriedServerSummaries::clear);
        assertThrows(UnsupportedOperationException.class, allGroupSummaries::clear);
        assertThrows(UnsupportedOperationException.class, queriedGroupSummaries::clear);
        assertThrows(UnsupportedOperationException.class, allPersistentServerSummaries::clear);
        assertThrows(UnsupportedOperationException.class, queriedPersistentServerSummaries::clear);
    }

    @Test
    void serverByIdMatchesOnlyTheExactIdText() {
        assertEquals(LOBBY_1, CONTENTS.findServerSummaryById(LOBBY_1).getServerId());
        assertNull(CONTENTS.findServerSummaryById(LOBBY_1.toUpperCase()));
    }

    @Test
    void groupIsFoundByIdAndByName() {
        assertEquals(GAME, CONTENTS.findGroupSummaryById(GAME).getServerGroupId());
        assertEquals(GAME, CONTENTS.findGroupSummaryByName("game").getServerGroupId());
    }

    @Test
    void persistentServerIsFoundByIdAndByName() {
        assertEquals(SURVIVAL, CONTENTS.findPersistentServerSummaryById(SURVIVAL).getPersistentServerId());
        assertEquals(SURVIVAL, CONTENTS.findPersistentServerSummaryByName("survival").getPersistentServerId());
    }

    private static ModelsServerSummary buildServerSummary(String id, String groupId, String persistentServerId, int numericalId,
                                                          ServerState state, String serverhostId, String createdAt, String updatedAt) {
        return new ModelsServerSummary()
                .serverId(id)
                .serverGroupId(groupId)
                .persistentServerId(persistentServerId)
                .numericalId(numericalId)
                .state(ModelsServerSummary.StateEnum.fromValue(state.name()))
                .serverhostId(serverhostId)
                .createdAt(createdAt)
                .updatedAt(updatedAt);
    }

    private static ModelsServerGroupSummary buildGroupSummary(String id, String name, String type, String... tags) {
        return new ModelsServerGroupSummary()
                .serverGroupId(id)
                .name(name)
                .type(type)
                .tags(List.of(tags));
    }

    private static ModelsPersistentServerSummary buildPersistentServerSummary(String id, String name, String type, boolean active,
                                                                              String serverhostId, String... tags) {
        return new ModelsPersistentServerSummary()
                .persistentServerId(id)
                .name(name)
                .type(type)
                .active(active)
                .serverhostId(serverhostId)
                .tags(List.of(tags));
    }

    private static List<String> listServerIds(ServerQuery query) {
        List<String> ids = new ArrayList<>();
        for (ModelsServerSummary serverSummary : CONTENTS.listServerSummaries(query)) {
            ids.add(serverSummary.getServerId());
        }
        return ids;
    }

    private static List<String> listGroupIds(GroupQuery query) {
        List<String> ids = new ArrayList<>();
        for (ModelsServerGroupSummary groupSummary : CONTENTS.listGroupSummaries(query)) {
            ids.add(groupSummary.getServerGroupId());
        }
        return ids;
    }

    private static List<String> listPersistentServerIds(PersistentServerQuery query) {
        List<String> ids = new ArrayList<>();
        for (ModelsPersistentServerSummary persistentServerSummary : CONTENTS.listPersistentServerSummaries(query)) {
            ids.add(persistentServerSummary.getPersistentServerId());
        }
        return ids;
    }
}
