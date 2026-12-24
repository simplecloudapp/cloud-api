package app.simplecloud.api.internal.server;

import app.simplecloud.api.cache.CacheConfig;
import app.simplecloud.api.cache.QueryCache;
import app.simplecloud.api.cache.QueryKey;
import app.simplecloud.api.group.GroupServerType;
import app.simplecloud.api.internal.cache.QueryCacheImpl;
import app.simplecloud.api.internal.cache.ServerCacheKeys;
import app.simplecloud.api.internal.networkcopy.NetworkCopies;
import app.simplecloud.api.internal.networkcopy.StateRows;
import app.simplecloud.api.server.Server;
import app.simplecloud.api.server.ServerQuery;
import app.simplecloud.api.server.ServerState;
import build.buf.gen.simplecloud.controller.v2.NetworkState;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import java.util.List;
import java.util.Optional;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import static app.simplecloud.api.internal.networkcopy.StateRows.createId;
import static app.simplecloud.api.internal.networkcopy.StateRows.encodeId;
import static app.simplecloud.api.internal.networkcopy.StateRows.createGroup;
import static app.simplecloud.api.internal.networkcopy.StateRows.createPersistentServer;
import static app.simplecloud.api.internal.networkcopy.StateRows.createServer;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CopiedServerReaderTest {

    private static final int LOBBY = 0xa0;
    private static final int GAME = 0xa1;
    private static final int BUILD = 0xb0;
    private static final int HOST = 0xc0;

    private static final NetworkState NETWORK = NetworkState.newBuilder()
            .addServerGroups(createGroup(LOBBY, "lobby").addTags("main").addTags("eu"))
            .addServerGroups(createGroup(GAME, "game").setType("PROXY").addTags("eu"))
            .addPersistentServers(createPersistentServer(BUILD, "build").addTags("main"))
            .addServers(createServer(5, 1).setPersistentServerId(encodeId(createId(BUILD))).setCreatedAtMicros(2_000_000))
            .addServers(createServer(4, 1).setServerGroupId(encodeId(createId(GAME))).setCreatedAtMicros(1_500_000))
            .addServers(createServer(2, 2).setServerGroupId(encodeId(createId(LOBBY))).setCreatedAtMicros(1_000_000))
            .addServers(createServer(3, 1).setServerGroupId(encodeId(createId(LOBBY))).setCreatedAtMicros(3_000_000)
                    .setState("INGAME").setServerhostId(encodeId(createId(HOST))))
            .addServers(createServer(6, 7).setState("QUEUED").setCreatedAtMicros(4_000_000))
            .build();

    private final QueryCache cache = new QueryCacheImpl(CacheConfig.DEFAULT);
    private final CopiedServerReader reader =
            new CopiedServerReader(NetworkCopies.createContents(NETWORK), cache);

    static Stream<Arguments> queries() {
        return Stream.of(
                createCase("no filter", ServerQuery.create(), 3, 2, 4, 5, 6),
                createCase("empty filter", ServerQuery.create().filterByState(), 3, 2, 4, 5, 6),
                createCase("group ID in upper case", ServerQuery.create().filterByServerGroupId(createId(LOBBY).toUpperCase()), 3, 2),
                createCase("states", ServerQuery.create().filterByState(ServerState.INGAME, ServerState.QUEUED), 3, 6),
                createCase("serverhost", ServerQuery.create().filterByServerhostId(createId(HOST)), 3),
                createCase("persistent server ID", ServerQuery.create().filterByPersistentServerId(createId(BUILD)), 5),
                createCase("name of a persistent server", ServerQuery.create().filterByServerGroupName("build", "game"), 4, 5),
                createCase("name in another case", ServerQuery.create().filterByServerGroupName("LOBBY")),
                createCase("type", ServerQuery.create().filterByServerGroupType(GroupServerType.PROXY), 4),
                createCase("any of the tags", ServerQuery.create().filterByServerGroupTags("main", "other"), 3, 2, 5),
                createCase("several filters", ServerQuery.create().filterByServerGroupTags("eu").filterByNumericalId(1), 3, 4),
                createCase("sorted", ServerQuery.create().sortBy("created_at"), 2, 4, 5, 3, 6),
                createCase("sorted down", ServerQuery.create().sortBy("created_at").sortOrder("desc"), 6, 3, 5, 4, 2),
                createCase("ties keep the usual order", ServerQuery.create().sortBy("numerical_id"), 3, 4, 5, 2, 6),
                createCase("ties keep it also when sorted down",
                        ServerQuery.create().sortBy("numerical_id").sortOrder("desc"), 6, 2, 3, 4, 5),
                createCase("sorted by state", ServerQuery.create().sortBy("state"), 2, 4, 5, 3, 6)
        );
    }

    private static Arguments createCase(String name, ServerQuery query, int... expectedIds) {
        List<String> ids = IntStream.of(expectedIds).mapToObj(StateRows::createId).toList();
        return Arguments.of(name, query, ids);
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("queries")
    void listsServersLikeTheController(String name, ServerQuery query, List<String> expectedIds) {
        ServerListRequest request = ServerListRequest.capture(query);

        assertTrue(request.isAnswerableByCopy());
        List<Server> servers = reader.listServers(request).join();
        assertEquals(expectedIds, servers.stream().map(Server::getServerId).toList());
    }

    @Test
    void readsDropOlderCachedAnswers() {
        List<QueryKey> keys = List.of(
                ServerCacheKeys.createIdKey(createId(2)),
                ServerCacheKeys.createNumericalIdKey("lobby", 2),
                ServerCacheKeys.createUnfilteredListKey()
        );
        keys.forEach(key -> cache.set(key, "older answer"));

        reader.findServerById(createId(2)).join();
        reader.findServerByNumericalId("lobby", 2).join();
        reader.listServers(ServerListRequest.capture(null)).join();

        keys.forEach(key -> assertNull(cache.get(key)));
    }

    static Stream<ServerQuery> queriesForTheController() {
        return Stream.of(
                ServerQuery.create().filterByServerGroupName("lobby,game"),
                ServerQuery.create().filterByServerGroupName(" lobby"),
                ServerQuery.create().filterByServerGroupTags(""),
                ServerQuery.create().filterByServerGroupId("lobby"),
                ServerQuery.create().filterByServerhostId(""),
                ServerQuery.create().filterByState(ServerState.UNKNOWN_STATE),
                ServerQuery.create().filterByServerGroupType(GroupServerType.UNKNOWN_SERVER),
                ServerQuery.create().sortBy("name"),
                ServerQuery.create().sortOrder("DESC")
        );
    }

    @ParameterizedTest
    @MethodSource("queriesForTheController")
    void leavesUnusualQueriesToTheController(ServerQuery query) {
        assertFalse(ServerListRequest.capture(query).isAnswerableByCopy());
    }

    @Test
    void findsAServerByItsNumericalId() {
        assertEquals(Optional.of(createId(2)), findId("lobby", 2));
        assertEquals(Optional.of(createId(5)), findId("build", 1));
        assertEquals(Optional.empty(), findId("lobby", 3));
        assertEquals(Optional.empty(), findId(null, 1));
    }

    @Test
    void serversCarryTheirGroupOrPersistentServer() {
        Server groupServer = reader.findServerById(createId(3)).join().orElseThrow();
        Server persistentServer = reader.findServerById(createId(5)).join().orElseThrow();

        assertEquals("lobby", groupServer.getGroup().getName());
        assertEquals("build", persistentServer.getPersistentServer().getName());
    }

    private Optional<String> findId(String groupName, int numericalId) {
        return reader.findServerByNumericalId(groupName, numericalId).join().map(Server::getServerId);
    }
}
