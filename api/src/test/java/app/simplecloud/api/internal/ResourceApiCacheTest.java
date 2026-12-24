package app.simplecloud.api.internal;

import app.simplecloud.api.CloudApiOptions;
import app.simplecloud.api.cache.CacheConfig;
import app.simplecloud.api.cache.QueryKey;
import app.simplecloud.api.group.CreateGroupRequest;
import app.simplecloud.api.group.GroupQuery;
import app.simplecloud.api.group.GroupServerType;
import app.simplecloud.api.group.UpdateGroupRequest;
import app.simplecloud.api.internal.blueprint.BlueprintWriter;
import app.simplecloud.api.internal.cache.QueryCacheImpl;
import app.simplecloud.api.internal.group.GroupApiImpl;
import app.simplecloud.api.internal.networkcopy.NetworkCopies;
import app.simplecloud.api.internal.persistentserver.PersistentServerApiImpl;
import app.simplecloud.api.internal.server.ServerApiImpl;
import app.simplecloud.api.internal.web.ApiClients;
import app.simplecloud.api.persistentserver.CreatePersistentServerRequest;
import app.simplecloud.api.persistentserver.PersistentServerQuery;
import app.simplecloud.api.persistentserver.UpdatePersistentServerRequest;
import app.simplecloud.api.server.ServerQuery;
import app.simplecloud.api.server.ServerState;
import app.simplecloud.api.server.UpdateServerRequest;
import app.simplecloud.api.web.ApiClient;
import app.simplecloud.api.web.apis.BlueprintsApi;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Named;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.function.Function;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Covers how the server, group and persistent server APIs use the cache. Users can invalidate
 * entries by key, so the expected keys are written out here.
 */
class ResourceApiCacheTest {

    private static final String GROUP_ID = "0a000000-0000-4000-8000-000000000001";
    private static final String HOST_ID = "0a000000-0000-4000-8000-000000000002";
    private static final String PERSISTENT_SERVER_ID = "0a000000-0000-4000-8000-000000000003";
    private static final String ID = "6f1c2d3e-4a5b-4c6d-8e7f-901234567890";

    private final QueryCacheImpl cache = new QueryCacheImpl(CacheConfig.DEFAULT);
    private FakeController controller;

    @BeforeEach
    void startController() throws Exception {
        controller = new FakeController();
        controller.answer("GET /v0/servers", 200,
                "{\"servers\":[{\"server_id\":\"" + ID + "\",\"numerical_id\":1}]}");
        controller.answer("GET /v0/server-groups", 200,
                "{\"server_groups\":[{\"server_group_id\":\"" + ID + "\",\"name\":\"Lobby\"}]}");
        controller.answer("GET /v0/persistent-servers", 200,
                "{\"persistent_servers\":[{\"persistent_server_id\":\"" + ID + "\",\"name\":\"Lobby\"}]}");
        controller.answer("PATCH /v0/servers", 200, "{\"server\":{\"server_id\":\"" + ID + "\"}}");
    }

    @AfterEach
    void stopController() {
        controller.close();
        cache.close();
    }

    /** The three APIs of one client, sharing its cache and executor. */
    private record Apis(ServerApiImpl server, GroupApiImpl group, PersistentServerApiImpl persistentServer) {
    }

    private Apis apisOn(Executor executor) {
        CloudApiOptions options = controller.options();
        ApiClient http = ApiClients.create(options);
        BlueprintWriter blueprintWriter = new BlueprintWriter(options, new BlueprintsApi(http));
        return new Apis(
                new ServerApiImpl(options, cache, NetworkCopies.createEmpty(), http, executor),
                new GroupApiImpl(options, cache, NetworkCopies.createEmpty(), http, blueprintWriter, executor),
                new PersistentServerApiImpl(options, cache, NetworkCopies.createEmpty(), http, blueprintWriter, executor)
        );
    }

    private static Arguments read(String name, Function<Apis, CompletableFuture<?>> read, Object... keyParts) {
        return Arguments.of(name, read, QueryKey.of(keyParts));
    }

    static Stream<Arguments> readsAndTheirKeys() {
        return Stream.of(
                read("server by ID", apis -> apis.server().getServerById(ID), "server", ID),
                read("server by numerical ID", apis -> apis.server().getServerByNumericalId("Lobby", 1),
                        "server", "numerical", "Lobby", 1),
                read("servers of a group", apis -> apis.server().getServersByGroup("Lobby"), "servers", "group", "Lobby"),
                read("servers, no query", apis -> apis.server().getAllServers(null), "servers"),
                read("servers, unset filters", apis -> apis.server().getAllServers(ServerQuery.create()),
                        "servers", "query", null, null, null, null, null, null, null, null, null, null),
                read("servers, empty filter", apis -> apis.server().getAllServers(ServerQuery.create().filterByState()),
                        "servers", "query", null, List.of(), null, null, null, null, null, null, null, null),
                read("servers, every filter", apis -> apis.server().getAllServers(everyServerFilter()),
                        "servers", "query", List.of(GROUP_ID), List.of(ServerState.AVAILABLE), HOST_ID, PERSISTENT_SERVER_ID,
                        List.of(GroupServerType.SERVER), List.of("Lobby"), List.of("tag-1"), List.of(1), "state", "asc"),
                read("group by ID", apis -> apis.group().getGroupById(ID), "group", ID),
                read("group by name", apis -> apis.group().getGroupByName("Lobby"), "group", "name", "Lobby"),
                read("groups, no query", apis -> apis.group().getAllGroups(null), "groups"),
                read("groups, unset filters", apis -> apis.group().getAllGroups(GroupQuery.create()),
                        "groups", "query", null, null, null),
                read("persistent server by ID", apis -> apis.persistentServer().getPersistentServerById(ID),
                        "persistentServer", ID),
                read("persistent server by name", apis -> apis.persistentServer().getPersistentServerByName("Lobby"),
                        "persistentServer", "name", "Lobby"),
                read("persistent servers, no query", apis -> apis.persistentServer().getAllPersistentServers(null),
                        "persistentServers"),
                read("persistent servers, empty tags",
                        apis -> apis.persistentServer().getAllPersistentServers(PersistentServerQuery.create().filterByTags()),
                        "persistentServers", "query", null, null, List.of(), null)
        );
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("readsAndTheirKeys")
    void read_isCachedUnderItsPublishedKey(String name, Function<Apis, CompletableFuture<?>> read, QueryKey expected) {
        read.apply(apisOn(Runnable::run)).join();

        assertEquals(Set.of(expected), Set.copyOf(cache.getKeys()));
    }

    static Stream<Named<Function<Apis, CompletableFuture<? extends List<?>>>>> lists() {
        return Stream.of(
                Named.of("servers", apis -> apis.server().getAllServers()),
                Named.of("servers of a group", apis -> apis.server().getServersByGroup("Lobby")),
                Named.of("groups", apis -> apis.group().getAllGroups()),
                Named.of("persistent servers", apis -> apis.persistentServer().getAllPersistentServers())
        );
    }

    @ParameterizedTest
    @MethodSource("lists")
    void cachedList_isCopiedForEachCaller(Function<Apis, CompletableFuture<? extends List<?>>> list) {
        Apis apis = apisOn(Runnable::run);

        list.apply(apis).join().clear();

        assertEquals(1, list.apply(apis).join().size());
        assertEquals(1, controller.requests().size());
    }

    private static Arguments write(String name, Function<Apis, CompletableFuture<?>> write, Set<QueryKey> dropped) {
        return Arguments.of(name, write, dropped);
    }

    static Stream<Arguments> writesAndTheEntriesTheyDrop() {
        QueryKey server = QueryKey.of("server", ID);
        QueryKey group = QueryKey.of("group", ID);
        QueryKey persistentServer = QueryKey.of("persistentServer", ID);
        Set<QueryKey> serverListsAndNumericalIds = Set.of(
                QueryKey.of("servers"), QueryKey.of("servers", "group", "Lobby"), QueryKey.of("server", "numerical", "Lobby", 1));
        Set<QueryKey> groupListsAndNames = Set.of(QueryKey.of("groups"), QueryKey.of("group", "name", "Lobby"));
        Set<QueryKey> persistentServerListsAndNames = Set.of(
                QueryKey.of("persistentServers"), QueryKey.of("persistentServer", "name", "Lobby"));
        // Every server embeds its group or persistent server, so a change of either outdates all of them.
        Set<QueryKey> allServers = with(serverListsAndNumericalIds, server, QueryKey.of("server", "other-id"));
        return Stream.of(
                write("stop server", apis -> apis.server().stopServer(ID), with(serverListsAndNumericalIds, server)),
                write("update server", apis -> apis.server().updateServer(ID, new UpdateServerRequest()),
                        serverListsAndNumericalIds),
                write("update server properties", apis -> apis.server().updateServerProperties(ID, Map.of()),
                        with(serverListsAndNumericalIds, server)),
                write("delete server properties", apis -> apis.server().deleteServerProperties(ID, List.of("key")),
                        with(serverListsAndNumericalIds, server)),
                write("create group", apis -> apis.group().createGroup(new CreateGroupRequest("Lobby")), union(groupListsAndNames, allServers)),
                write("update group", apis -> apis.group().updateGroup(ID, UpdateGroupRequest.builder().build()),
                        union(groupListsAndNames, allServers)),
                write("delete group", apis -> apis.group().deleteGroup(ID), union(with(groupListsAndNames, group), allServers)),
                write("update group properties", apis -> apis.group().updateGroupProperties(ID, Map.of()),
                        union(with(groupListsAndNames, group), allServers)),
                write("delete group properties", apis -> apis.group().deleteGroupProperties(ID, List.of("key")),
                        union(with(groupListsAndNames, group), allServers)),
                write("create persistent server",
                        apis -> apis.persistentServer().createPersistentServer(
                                CreatePersistentServerRequest.builder().name("Lobby").build()),
                        union(persistentServerListsAndNames, allServers)),
                write("delete persistent server", apis -> apis.persistentServer().deletePersistentServer(ID),
                        union(with(persistentServerListsAndNames, persistentServer), allServers)),
                // The update caches the persistent server from its answer under its ID.
                write("update persistent server",
                        apis -> apis.persistentServer().updatePersistentServer(
                                ID, UpdatePersistentServerRequest.builder().build()),
                        union(persistentServerListsAndNames, allServers)),
                write("update persistent server properties",
                        apis -> apis.persistentServer().updatePersistentServerProperties(ID, Map.of()),
                        union(with(persistentServerListsAndNames, persistentServer), allServers)),
                write("delete persistent server properties",
                        apis -> apis.persistentServer().deletePersistentServerProperties(ID, List.of("key")),
                        union(with(persistentServerListsAndNames, persistentServer), allServers))
        );
    }

    private static Set<QueryKey> with(Set<QueryKey> keys, QueryKey... additional) {
        return union(keys, Set.of(additional));
    }

    private static Set<QueryKey> union(Set<QueryKey> first, Set<QueryKey> second) {
        Set<QueryKey> all = new HashSet<>(first);
        all.addAll(second);
        return all;
    }

    private static final Set<QueryKey> SEEDED = Set.of(
            QueryKey.of("server", ID), QueryKey.of("server", "other-id"), QueryKey.of("servers"),
            QueryKey.of("servers", "group", "Lobby"), QueryKey.of("server", "numerical", "Lobby", 1),
            QueryKey.of("group", ID), QueryKey.of("group", "other-id"), QueryKey.of("groups"),
            QueryKey.of("group", "name", "Lobby"),
            QueryKey.of("persistentServer", ID), QueryKey.of("persistentServer", "other-id"),
            QueryKey.of("persistentServers"), QueryKey.of("persistentServer", "name", "Lobby"),
            QueryKey.of("player", ID)
    );

    @ParameterizedTest(name = "{0}")
    @MethodSource("writesAndTheEntriesTheyDrop")
    void write_dropsOnlyTheEntriesItOutdates(String name, Function<Apis, CompletableFuture<?>> write, Set<QueryKey> dropped) {
        SEEDED.forEach(key -> cache.set(key, "seeded"));

        write.apply(apisOn(Runnable::run)).join();

        Set<QueryKey> missing = new HashSet<>(SEEDED);
        missing.removeAll(cache.getKeys());
        assertEquals(dropped, missing);
    }

    @Test
    void rejectedEdits_dropNothing() {
        for (String endpoint : List.of("PATCH /v0/server-groups", "PATCH /v0/server-groups/properties",
                "DELETE /v0/server-groups/properties", "PATCH /v0/persistent-servers",
                "PATCH /v0/persistent-servers/properties", "DELETE /v0/persistent-servers/properties")) {
            controller.answer(endpoint, 409, "{}");
        }
        SEEDED.forEach(key -> cache.set(key, "seeded"));
        Apis apis = apisOn(Runnable::run);

        List<CompletableFuture<?>> edits = List.of(
                apis.group().updateGroup(ID, UpdateGroupRequest.builder().build()),
                apis.group().updateGroupProperties(ID, Map.of()),
                apis.group().deleteGroupProperties(ID, List.of("key")),
                apis.persistentServer().updatePersistentServer(ID, UpdatePersistentServerRequest.builder().build()),
                apis.persistentServer().updatePersistentServerProperties(ID, Map.of()),
                apis.persistentServer().deletePersistentServerProperties(ID, List.of("key"))
        );

        edits.forEach(edit -> assertTrue(edit.isCompletedExceptionally()));
        assertEquals(SEEDED, Set.copyOf(cache.getKeys()));
    }

    @Test
    void editWhoseAnswerCannotBeRead_stillDropsItsEntries() {
        controller.answer("PATCH /v0/servers", 200, "{}");
        cache.set(QueryKey.of("server", ID), "seeded");

        CompletableFuture<?> edit = apisOn(Runnable::run).server().updateServer(ID, new UpdateServerRequest());

        assertTrue(edit.isCompletedExceptionally());
        assertEquals(Set.of(), Set.copyOf(cache.getKeys()));
    }

    /** The server read started before the edit, so its answer can still embed the old group. */
    @Test
    void serverReadRunningDuringAGroupEdit_isNotCached() {
        Queue<Runnable> waiting = new ArrayDeque<>();
        CompletableFuture<?> read = apisOn(waiting::add).server().getServerById(ID);

        apisOn(Runnable::run).group().updateGroup(ID, UpdateGroupRequest.builder().build()).join();
        waiting.remove().run();
        read.join();

        assertEquals(Set.of(QueryKey.of("group", ID)), Set.copyOf(cache.getKeys()));
    }

    private static ServerQuery everyServerFilter() {
        return ServerQuery.create()
                .filterByServerGroupId(GROUP_ID)
                .filterByState(ServerState.AVAILABLE)
                .filterByServerhostId(HOST_ID)
                .filterByPersistentServerId(PERSISTENT_SERVER_ID)
                .filterByServerGroupType(GroupServerType.SERVER)
                .filterByServerGroupName("Lobby")
                .filterByServerGroupTags("tag-1")
                .filterByNumericalId(1)
                .sortBy("state")
                .sortOrder("asc");
    }

    /**
     * Regression test: the request used to read the query when it was sent, so a query changed in
     * between cached the changed list under the key of the original one.
     */
    @Test
    void list_requestsTheFiltersSetWhenItWasCalled() {
        Queue<Runnable> waiting = new ArrayDeque<>();
        Apis apis = apisOn(waiting::add);
        ServerQuery servers = everyServerFilter();
        GroupQuery groups = GroupQuery.create().filterByType(GroupServerType.PROXY).filterByTag("tag-1").limit(5);
        PersistentServerQuery persistentServers = PersistentServerQuery.create()
                .filterByTags("tag-1", "tag-2").filterByActive(true).filterByServerhostId(HOST_ID).limit(5);

        apis.server().getAllServers(servers);
        apis.group().getAllGroups(groups);
        apis.persistentServer().getAllPersistentServers(persistentServers);
        servers.filterByServerGroupId("later").filterByState(ServerState.STOPPING).filterByServerhostId("later")
                .filterByPersistentServerId("later").filterByServerGroupType(GroupServerType.PROXY)
                .filterByServerGroupName("later").filterByServerGroupTags("later").filterByNumericalId(2)
                .sortBy("later").sortOrder("later");
        groups.filterByType(GroupServerType.SERVER).filterByTag("later").limit(9);
        persistentServers.filterByTags("later").filterByActive(false).filterByServerhostId("later").limit(9);
        waiting.forEach(Runnable::run);

        assertEquals(List.of(
                "GET /v0/servers?server_group_id=" + GROUP_ID + "&state=AVAILABLE&serverhost_id=" + HOST_ID
                        + "&persistent_server_id=" + PERSISTENT_SERVER_ID + "&type=SERVER&name=Lobby&tags=tag-1&numerical_id=1"
                        + "&sort_by=state&sort_order=asc",
                "GET /v0/server-groups?type=PROXY&tags=tag-1&limit=5",
                "GET /v0/persistent-servers?tags=tag-1,tag-2&active=true&serverhost_id=" + HOST_ID + "&limit=5"
        ), controller.requests());
    }

    /** One group name and one numerical ID name a single server, so an empty answer is asked again. */
    @Test
    void exactServerQuery_retriesWithTheFiltersSetWhenItWasCalled() {
        ServerQuery query = ServerQuery.create().filterByServerGroupName("Lobby").filterByNumericalId(1);
        controller.answer("GET /v0/servers", 200, "{\"servers\":[]}");
        controller.beforeAnswer(() -> query.filterByNumericalId(2));

        List<?> servers = apisOn(Runnable::run).server().getAllServers(query).join();

        assertTrue(servers.isEmpty());
        String expected = "GET /v0/servers?name=Lobby&numerical_id=1";
        assertEquals(List.of(expected, expected, expected), controller.requests());
        assertTrue(cache.getKeys().isEmpty(), "a final miss must not stay cached");
    }
}
