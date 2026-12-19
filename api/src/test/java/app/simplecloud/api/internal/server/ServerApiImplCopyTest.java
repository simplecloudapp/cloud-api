package app.simplecloud.api.internal.server;

import app.simplecloud.api.CloudApiException;
import app.simplecloud.api.CloudApiOptions;
import app.simplecloud.api.cache.CacheConfig;
import app.simplecloud.api.group.GroupServerType;
import app.simplecloud.api.internal.cache.NoOpQueryCache;
import app.simplecloud.api.internal.cache.QueryCacheImpl;
import app.simplecloud.api.internal.networkcopy.LocalControllerWithCopy;
import app.simplecloud.api.internal.networkcopy.NetworkCopy;
import app.simplecloud.api.internal.networkcopy.ReadMode;
import app.simplecloud.api.internal.web.ApiClients;
import app.simplecloud.api.server.Server;
import app.simplecloud.api.server.ServerQuery;
import app.simplecloud.api.server.ServerState;
import app.simplecloud.api.server.UpdateServerRequest;
import build.buf.gen.simplecloud.controller.v2.NetworkState;
import build.buf.gen.simplecloud.controller.v2.StateServer;
import com.google.protobuf.ByteString;
import okhttp3.HttpUrl;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executor;
import java.util.concurrent.FutureTask;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

import static app.simplecloud.api.internal.networkcopy.StateMessages.buildBatchToRevision6;
import static app.simplecloud.api.internal.networkcopy.StateMessages.buildPulseAtRevision5;
import static app.simplecloud.api.internal.networkcopy.StateMessages.buildStateServerGroup;
import static app.simplecloud.api.internal.networkcopy.StateMessages.toUuidBytes;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTimeout;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

class ServerApiImplCopyTest {

    private static final String NETWORK_ID = "0d000000-0000-4000-8000-000000000001";
    private static final String LOBBY_GROUP_ID = "0a000000-0000-4000-8000-000000000301";
    private static final String FIRST_SERVER_ID = "00000000-0000-4000-8000-000000000201";
    private static final String SECOND_SERVER_ID = "00000000-0000-4000-8000-000000000202";
    private static final String SNAPSHOT_LOAD = "GET /v0/network-state";
    private static final String SERVER_LIST_READ = "GET /v0/servers";
    private static final String SERVER_STOP = "DELETE /v0/servers";
    private static final String SERVER_UPDATE = "PATCH /v0/servers";
    private static final String SERVER_PROPERTIES_UPDATE = "PATCH /v0/servers/properties";
    private static final String SERVER_PROPERTIES_DELETE = "DELETE /v0/servers/properties";
    private static final String THIRD_SERVER_ID = "00000000-0000-4000-8000-000000000203";
    private static final String SERVER_LIST_JSON = "{\"servers\":[{\"server_id\":\"" + FIRST_SERVER_ID + "\","
            + "\"server_group_id\":\"" + LOBBY_GROUP_ID + "\",\"numerical_id\":1,\"state\":\"AVAILABLE\"}]}";
    private static final String THIRD_SERVER_LIST_JSON = "{\"servers\":[{\"server_id\":\"" + THIRD_SERVER_ID + "\","
            + "\"server_group_id\":\"" + LOBBY_GROUP_ID + "\",\"numerical_id\":3,\"state\":\"STARTING\"}]}";
    private static final String WRITE_RESPONSE_JSON = "{\"server\":{\"server_id\":\"" + FIRST_SERVER_ID + "\",\"state\":\"AVAILABLE\"},"
            + "\"properties\":{\"motd\":\"hello\"}}";

    private LocalControllerWithCopy localController;
    private NetworkCopy networkCopy;
    private ServerApiImpl api;

    @BeforeEach
    void startControllerAndSynchronizer() throws IOException {
        localController = new LocalControllerWithCopy(NETWORK_ID, buildSnapshot());
        localController.serveList(SERVER_LIST_READ, SERVER_LIST_JSON);
        localController.replyToWritesWith(WRITE_RESPONSE_JSON);
        networkCopy = localController.getNetworkCopy();
        api = new ServerApiImpl(buildOptions(), new NoOpQueryCache(), ApiClients.create(buildOptions()), Runnable::run, networkCopy);
    }

    @AfterEach
    void stopController() throws IOException {
        localController.close();
    }

    @Test
    void losingTheCopyAfterSelectionFailsOnlyThatRead() throws InterruptedException {
        localController.receive("pulse", buildPulseAtRevision5());
        assertEquals(ReadMode.LOCAL, networkCopy.awaitReadMode().join());

        localController.reportConnectionChange();

        CompletableFuture<List<Server>> read = networkCopy.listServers(null);
        CompletionException failure = assertThrows(CompletionException.class, read::join);
        CloudApiException cause = assertInstanceOf(CloudApiException.class, failure.getCause());
        assertEquals(CloudApiException.Reason.UNAVAILABLE, cause.getReason());

        assertEquals(ReadMode.HTTP, networkCopy.awaitReadMode().join());
        assertEquals(List.of(FIRST_SERVER_ID), listServerIds(api.getAllServers(null).join()));
        assertEquals(List.of(SNAPSHOT_LOAD, SERVER_LIST_READ), localController.getRequests());
    }

    @Test
    void findServerByIdAnswersFromTheCopy() throws InterruptedException {
        localController.receive("pulse", buildPulseAtRevision5());

        Optional<Server> server = api.findServerById(SECOND_SERVER_ID).join();

        assertEquals(SECOND_SERVER_ID, server.orElseThrow().getServerId());
        assertEquals(List.of(SNAPSHOT_LOAD), localController.getRequests());
    }

    @Test
    void findServerByNumericalIdAnswersFromTheCopy() throws InterruptedException {
        localController.receive("pulse", buildPulseAtRevision5());

        Optional<Server> server = api.findServerByNumericalId("lobby", 2).join();

        assertEquals(SECOND_SERVER_ID, server.orElseThrow().getServerId());
        assertEquals(List.of(SNAPSHOT_LOAD), localController.getRequests());
    }

    @Test
    void aServerFromTheCopyHasReadOnlyProperties() throws InterruptedException {
        localController.receive("pulse", buildPulseAtRevision5());

        Server server = api.findServerById(FIRST_SERVER_ID).join().orElseThrow();

        assertThrows(UnsupportedOperationException.class, () -> server.getProperties().put("motd", "changed"));
        assertSame(server, api.findServerById(FIRST_SERVER_ID).join().orElseThrow());
        assertEquals(Map.of(), server.getProperties());
    }

    @Test
    void getServersByGroupAnswersFromTheCopy() throws InterruptedException {
        localController.receive("pulse", buildPulseAtRevision5());

        List<Server> servers = api.getServersByGroup("lobby").join();

        assertEquals(List.of(FIRST_SERVER_ID, SECOND_SERVER_ID), listServerIds(servers));
        assertEquals(List.of(SNAPSHOT_LOAD), localController.getRequests());
    }

    @Test
    void getAllServersAnswersFromTheCopy() throws InterruptedException {
        localController.receive("pulse", buildPulseAtRevision5());
        ServerQuery query = ServerQuery.create().filterByNumericalId(2);

        List<Server> servers = api.getAllServers(query).join();

        assertEquals(List.of(SECOND_SERVER_ID), listServerIds(servers));
        assertEquals(List.of(SNAPSHOT_LOAD), localController.getRequests());
    }

    @Test
    void readAnsweredByTheCopyNeverUsesTheExecutor() throws InterruptedException {
        Executor executorThatFailsTheTest = command -> fail("the read used the executor");
        ServerApiImpl apiWithFailingExecutor = new ServerApiImpl(
                buildOptions(),
                new NoOpQueryCache(),
                ApiClients.create(buildOptions()),
                executorThatFailsTheTest,
                networkCopy
        );
        localController.receive("pulse", buildPulseAtRevision5());

        CompletableFuture<List<Server>> servers = apiWithFailingExecutor.getAllServers(null);

        assertTrue(servers.isDone());
        assertEquals(List.of(FIRST_SERVER_ID, SECOND_SERVER_ID), listServerIds(servers.join()));
    }

    @Test
    void aRefusedQueryFailsItsFutureOverHttpAndFromTheCopyWithoutARequest() throws InterruptedException {
        ServerQuery unknownSortQuery = ServerQuery.create().sortBy("player_count");

        List<CompletableFuture<?>> httpFutures = runEachRefusedRead(unknownSortQuery);
        localController.receive("pulse", buildPulseAtRevision5());
        List<CompletableFuture<?>> copyFutures = runEachRefusedRead(unknownSortQuery);

        httpFutures.forEach(ServerApiImplCopyTest::assertInvalidRequest);
        copyFutures.forEach(ServerApiImplCopyTest::assertInvalidRequest);
        assertEquals(List.of(SNAPSHOT_LOAD), localController.getRequests());
    }

    @Test
    void aNullInAFilterListFailsTheFutureWhenTheCopyAnswers() throws InterruptedException {
        localController.receive("pulse", buildPulseAtRevision5());
        List<ServerQuery> queriesWithANull = List.of(
                ServerQuery.create().filterByState(ServerState.AVAILABLE, null),
                ServerQuery.create().filterByServerGroupType((GroupServerType) null),
                ServerQuery.create().filterByNumericalId(1, null));

        for (ServerQuery queryWithANull : queriesWithANull) {
            CompletableFuture<List<Server>> servers = assertDoesNotThrow(() -> api.getAllServers(queryWithANull));
            assertInvalidRequest(servers);
        }
        assertEquals(List.of(SNAPSHOT_LOAD), localController.getRequests());
    }

    @Test
    void lookupOfAServerTheCopyLacksFindsNothingWithoutAskingTheController() throws InterruptedException {
        localController.receive("pulse", buildPulseAtRevision5());
        localController.serveList(SERVER_LIST_READ, THIRD_SERVER_LIST_JSON);

        Optional<Server> serverFoundById = api.findServerById(THIRD_SERVER_ID).join();
        Optional<Server> serverFoundByNumericalId = api.findServerByNumericalId("lobby", 3).join();

        assertEquals(Optional.empty(), serverFoundById);
        assertEquals(Optional.empty(), serverFoundByNumericalId);
        assertEquals(List.of(SNAPSHOT_LOAD), localController.getRequests());
    }

    @Test
    void lookupThatMissesInTheCopyIgnoresAnEntryCachedBeforeTheCopyAnswered() throws InterruptedException {
        ServerApiImpl cachingApi = new ServerApiImpl(
                buildOptions(),
                new QueryCacheImpl(CacheConfig.DEFAULT),
                ApiClients.create(buildOptions()),
                Runnable::run,
                networkCopy
        );
        localController.serveList(SERVER_LIST_READ, THIRD_SERVER_LIST_JSON);
        cachingApi.findServerById(THIRD_SERVER_ID).join();
        localController.receive("pulse", buildPulseAtRevision5());
        localController.serveList(SERVER_LIST_READ, "{\"servers\":[]}");

        Optional<Server> found = cachingApi.findServerById(THIRD_SERVER_ID).join();

        assertEquals(Optional.empty(), found);
    }

    @Test
    void withoutACopyEachReadAsksTheController() {
        ServerApiImpl apiWithoutCopy = new ServerApiImpl(
                buildOptions(),
                new NoOpQueryCache(),
                ApiClients.create(buildOptions()),
                Runnable::run,
                LocalControllerWithCopy.disconnectedNetworkCopy()
        );

        Optional<Server> serverFoundById = apiWithoutCopy.findServerById(FIRST_SERVER_ID).join();
        Optional<Server> serverFoundByNumericalId = apiWithoutCopy.findServerByNumericalId("lobby", 1).join();
        List<Server> serversOfGroup = apiWithoutCopy.getServersByGroup("lobby").join();
        List<Server> allServers = apiWithoutCopy.getAllServers(null).join();

        assertEquals(FIRST_SERVER_ID, serverFoundById.orElseThrow().getServerId());
        assertEquals(FIRST_SERVER_ID, serverFoundByNumericalId.orElseThrow().getServerId());
        assertEquals(List.of(FIRST_SERVER_ID), listServerIds(serversOfGroup));
        assertEquals(List.of(FIRST_SERVER_ID), listServerIds(allServers));
        assertEquals(List.of(SERVER_LIST_READ, SERVER_LIST_READ, SERVER_LIST_READ, SERVER_LIST_READ), localController.getRequests());

        List<HttpUrl> requests = localController.getRequestUrls();
        HttpUrl numericalLookup = requests.get(1);
        assertEquals("lobby", numericalLookup.queryParameter("name"));
        assertEquals("1", numericalLookup.queryParameter("numerical_id"));
        HttpUrl groupLookup = requests.get(2);
        assertEquals("lobby", groupLookup.queryParameter("name"));
        assertNull(groupLookup.queryParameter("numerical_id"));
        assertNull(requests.getLast().query());
    }

    @Test
    void aQueryChangedAfterTheCallKeepsItsFiltersInTheRequestAndItsRetries() throws InterruptedException {
        BlockingQueue<Runnable> heldTasks = new LinkedBlockingQueue<>();
        ServerApiImpl apiWithHeldExecutor = new ServerApiImpl(
                buildOptions(),
                new NoOpQueryCache(),
                ApiClients.create(buildOptions()),
                heldTasks::add,
                networkCopy
        );
        localController.serveList(SERVER_LIST_READ, "{\"servers\":[]}");
        ServerQuery exactLookup = ServerQuery.create().filterByServerGroupName("lobby").filterByNumericalId(1);

        CompletableFuture<List<Server>> servers = apiWithHeldExecutor.getAllServers(exactLookup);
        exactLookup.filterByServerGroupName("game").filterByNumericalId(2);
        // An exact lookup that finds nothing asks twice more.
        for (int request = 1; request <= 3; request++) {
            Runnable heldRequest = heldTasks.poll(5, TimeUnit.SECONDS);
            assertNotNull(heldRequest, "request " + request + " was not queued");
            heldRequest.run();
        }

        assertEquals(List.of(), servers.join());
        assertEquals(List.of(SERVER_LIST_READ, SERVER_LIST_READ, SERVER_LIST_READ), localController.getRequests());
        for (HttpUrl requestUrl : localController.getRequestUrls()) {
            assertEquals("lobby", requestUrl.queryParameter("name"));
            assertEquals("1", requestUrl.queryParameter("numerical_id"));
        }
    }

    @Test
    void localReadsLeaveTheHttpCacheIntact() throws InterruptedException {
        ServerApiImpl cachingApi = new ServerApiImpl(
                buildOptions(),
                new QueryCacheImpl(CacheConfig.DEFAULT),
                ApiClients.create(buildOptions()),
                Runnable::run,
                networkCopy
        );
        cachingApi.getAllServers(null).join();
        localController.receive("pulse", buildPulseAtRevision5());
        List<Server> local = cachingApi.getAllServers(null).join();
        assertEquals(List.of(FIRST_SERVER_ID, SECOND_SERVER_ID), listServerIds(local));

        localController.serveList(SERVER_LIST_READ, THIRD_SERVER_LIST_JSON);
        localController.reportConnectionChange();

        List<Server> servers = cachingApi.getAllServers(null).join();

        assertEquals(List.of(FIRST_SERVER_ID), listServerIds(servers));
    }

    @Test
    void stopServerReturnsOnceABatchBringsItsRevision() throws InterruptedException {
        localController.receive("pulse", buildPulseAtRevision5());
        FutureTask<Void> stop = new FutureTask<>(() -> api.stopServer(FIRST_SERVER_ID).join());
        Thread writer = Thread.ofPlatform().start(stop);

        localController.receiveOnceWaitingForARevision(writer, SERVER_STOP, buildBatchToRevision6());

        assertTimeout(Duration.ofSeconds(2), () -> stop.get());
        localController.assertReadableRevision(6);
    }

    @Test
    void updateServerReturnsOnceABatchBringsItsRevision() throws InterruptedException {
        localController.receive("pulse", buildPulseAtRevision5());
        FutureTask<Server> update = new FutureTask<>(() -> api.updateServer(FIRST_SERVER_ID, buildUpdateRequest()).join());
        Thread writer = Thread.ofPlatform().start(update);

        localController.receiveOnceWaitingForARevision(writer, SERVER_UPDATE, buildBatchToRevision6());

        Server updatedServer = assertTimeout(Duration.ofSeconds(2), () -> update.get());
        assertEquals(FIRST_SERVER_ID, updatedServer.getServerId());
        localController.assertReadableRevision(6);
    }

    @Test
    void updateServerWaitsForItsRevisionAlsoWhenTheResponseHasNoServer() throws InterruptedException {
        localController.receive("pulse", buildPulseAtRevision5());
        localController.replyToWritesWith("{}");
        FutureTask<Server> update = new FutureTask<>(() -> api.updateServer(FIRST_SERVER_ID, buildUpdateRequest()).join());
        Thread writer = Thread.ofPlatform().start(update);

        localController.receiveOnceWaitingForARevision(writer, SERVER_UPDATE, buildBatchToRevision6());

        assertTimeout(Duration.ofSeconds(2), () -> writer.join());
        assertThrows(ExecutionException.class, update::get);
        localController.assertReadableRevision(6);
    }

    @Test
    void afterUpdatingPropertiesTheNextLocalReadShowsTheChange() throws InterruptedException {
        localController.receive("pulse", buildPulseAtRevision5());
        Server before = api.getServerById(FIRST_SERVER_ID).join();
        var changedServer = buildLobbyStateServer(FIRST_SERVER_ID, 1).toBuilder()
                .setPropertiesJson(ByteString.copyFromUtf8("{\"motd\":\"hello\"}"));
        var batch = buildBatchToRevision6().toBuilder().addServers(changedServer).build();
        FutureTask<Map<String, Object>> update = new FutureTask<>(() ->
                api.updateServerProperties(FIRST_SERVER_ID, Map.of("motd", "hello")).join());
        Thread writer = Thread.ofPlatform().start(update);

        localController.receiveOnceWaitingForARevision(writer, SERVER_PROPERTIES_UPDATE, batch);

        Map<String, Object> properties = assertTimeout(Duration.ofSeconds(2), () -> update.get());
        assertEquals(Map.of("motd", "hello"), properties);
        assertThrows(UnsupportedOperationException.class, properties::clear);
        Server after = api.getServerById(FIRST_SERVER_ID).join();
        assertEquals("hello", after.getProperties().get("motd"));
        assertEquals(Map.of(), before.getProperties());
        assertEquals(List.of(SNAPSHOT_LOAD, SERVER_PROPERTIES_UPDATE), localController.getRequests());
    }

    @Test
    void deleteServerPropertiesReturnsOnceABatchBringsItsRevision() throws InterruptedException {
        localController.replyToWritesWith("{\"properties\":{\"limits\":{\"slots\":[1,null]}}}");
        localController.receive("pulse", buildPulseAtRevision5());
        FutureTask<Map<String, Object>> deletion = new FutureTask<>(() ->
                api.deleteServerProperties(FIRST_SERVER_ID, List.of("motd")).join());
        Thread writer = Thread.ofPlatform().start(deletion);

        localController.receiveOnceWaitingForARevision(writer, SERVER_PROPERTIES_DELETE, buildBatchToRevision6());

        Map<String, Object> properties = assertTimeout(Duration.ofSeconds(2), () -> deletion.get());
        Map<?, ?> limits = assertInstanceOf(Map.class, properties.get("limits"));
        List<?> slots = assertInstanceOf(List.class, limits.get("slots"));
        assertThrows(UnsupportedOperationException.class, properties::clear);
        assertThrows(UnsupportedOperationException.class, limits::clear);
        assertThrows(UnsupportedOperationException.class, slots::clear);
        localController.assertReadableRevision(6);
    }

    @Test
    void writesWithoutRevisionHeadersDoNotWaitAndKeepTheCopySilentUntilItLoadsAgain() throws InterruptedException {
        localController.receive("pulse", buildPulseAtRevision5());
        localController.omitRevisionHeaders();

        assertTimeout(Duration.ofSeconds(2), this::runEachWrite);
        assertFalse(networkCopy.canAnswerReads());
        localController.receive("pulse", buildPulseAtRevision5());

        localController.assertReadableRevision(5);
        assertEquals(List.of(SNAPSHOT_LOAD, SNAPSHOT_LOAD), listSnapshotLoads());
    }

    private List<String> listSnapshotLoads() {
        List<String> snapshotLoads = new ArrayList<>();
        for (String request : localController.getRequests()) {
            if (request.equals(SNAPSHOT_LOAD)) {
                snapshotLoads.add(request);
            }
        }
        return snapshotLoads;
    }

    private List<CompletableFuture<?>> runEachRefusedRead(ServerQuery refusedQuery) {
        return assertDoesNotThrow(() -> List.of(
                api.getAllServers(refusedQuery),
                api.getServersByGroup("lobby,game"),
                api.findServerByNumericalId(" lobby", 1),
                api.getServerByNumericalId("", 1)
        ));
    }

    private void runEachWrite() {
        api.stopServer(FIRST_SERVER_ID).join();
        api.updateServer(FIRST_SERVER_ID, buildUpdateRequest()).join();
        api.updateServerProperties(FIRST_SERVER_ID, Map.of("motd", "hello")).join();
        api.deleteServerProperties(FIRST_SERVER_ID, List.of("motd")).join();
    }

    private static UpdateServerRequest buildUpdateRequest() {
        return UpdateServerRequest.builder()
                .maxPlayers(30)
                .build();
    }

    private static NetworkState buildSnapshot() {
        return NetworkState.newBuilder()
                .setHistoryId(1)
                .setRevision(5)
                .addServerGroups(buildStateServerGroup(LOBBY_GROUP_ID, "lobby", "2026-11-17T09:00:00Z"))
                .addServers(buildLobbyStateServer(FIRST_SERVER_ID, 1))
                .addServers(buildLobbyStateServer(SECOND_SERVER_ID, 2))
                .build();
    }

    private static StateServer buildLobbyStateServer(String id, int numericalId) {
        return StateServer.newBuilder()
                .setId(toUuidBytes(id))
                .setServerGroupId(toUuidBytes(LOBBY_GROUP_ID))
                .setNumericalId(numericalId)
                .setState("AVAILABLE")
                .setPropertiesJson(ByteString.copyFromUtf8("{}"))
                .build();
    }

    private static void assertInvalidRequest(CompletableFuture<?> future) {
        CompletionException failure = assertThrows(CompletionException.class, future::join);
        CloudApiException refusal = assertInstanceOf(CloudApiException.class, failure.getCause());
        assertEquals(CloudApiException.Reason.INVALID_REQUEST, refusal.getReason());
    }

    private static List<String> listServerIds(List<Server> servers) {
        List<String> ids = new ArrayList<>();
        for (Server server : servers) {
            ids.add(server.getServerId());
        }
        return ids;
    }

    private CloudApiOptions buildOptions() {
        return CloudApiOptions.builder()
                .controllerUrl(localController.getControllerUrl())
                .networkId(NETWORK_ID)
                .networkSecret("network-password")
                .disableCache()
                .build();
    }
}
