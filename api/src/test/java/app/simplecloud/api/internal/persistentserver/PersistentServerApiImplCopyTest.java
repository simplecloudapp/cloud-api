package app.simplecloud.api.internal.persistentserver;

import app.simplecloud.api.CloudApiException;
import app.simplecloud.api.CloudApiOptions;
import app.simplecloud.api.cache.CacheConfig;
import app.simplecloud.api.group.GroupServerType;
import app.simplecloud.api.internal.cache.NoOpQueryCache;
import app.simplecloud.api.internal.cache.QueryCacheImpl;
import app.simplecloud.api.internal.networkcopy.LocalControllerWithCopy;
import app.simplecloud.api.internal.networkcopy.NetworkCopySynchronizer;
import app.simplecloud.api.internal.web.ApiClients;
import app.simplecloud.api.persistentserver.CreatePersistentServerRequest;
import app.simplecloud.api.persistentserver.PersistentServer;
import app.simplecloud.api.persistentserver.PersistentServerQuery;
import app.simplecloud.api.persistentserver.UpdatePersistentServerRequest;
import build.buf.gen.simplecloud.controller.v2.NetworkState;
import okhttp3.HttpUrl;
import okhttp3.OkHttpClient;
import okhttp3.mockwebserver.MockResponse;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executor;
import java.util.concurrent.FutureTask;

import static app.simplecloud.api.internal.networkcopy.StateMessages.buildBatchToRevision6;
import static app.simplecloud.api.internal.networkcopy.StateMessages.buildPulseAtRevision5;
import static app.simplecloud.api.internal.networkcopy.StateMessages.buildStatePersistentServer;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTimeout;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

class PersistentServerApiImplCopyTest {

    private static final String NETWORK_ID = "0d000000-0000-4000-8000-000000000001";
    private static final String SURVIVAL_ID = "0c000000-0000-4000-8000-000000000401";
    private static final String CREATIVE_ID = "0c000000-0000-4000-8000-000000000402";
    private static final String SNAPSHOT_LOAD = "GET /v0/network-state";
    private static final String PERSISTENT_SERVER_LIST_READ = "GET /v0/persistent-servers";
    private static final String PERSISTENT_SERVER_CREATE = "POST /v0/persistent-servers";
    private static final String PERSISTENT_SERVER_UPDATE = "PATCH /v0/persistent-servers";
    private static final String PERSISTENT_SERVER_DELETE = "DELETE /v0/persistent-servers";
    private static final String PERSISTENT_SERVER_PROPERTIES_UPDATE = "PATCH /v0/persistent-servers/properties";
    private static final String PERSISTENT_SERVER_PROPERTIES_DELETE = "DELETE /v0/persistent-servers/properties";
    private static final String SKYBLOCK_ID = "0c000000-0000-4000-8000-000000000403";
    private static final String BLUEPRINT_DELETE = "DELETE /v0/blueprints";
    private static final String PERSISTENT_SERVER_LIST_JSON = "{\"persistent_servers\":[{\"persistent_server_id\":\"" + SURVIVAL_ID + "\","
            + "\"name\":\"survival\",\"created_at\":\"2026-11-17T09:00:00Z\"}]}";
    private static final String SKYBLOCK_LIST_JSON = "{\"persistent_servers\":[{\"persistent_server_id\":\"" + SKYBLOCK_ID + "\","
            + "\"name\":\"skyblock\",\"created_at\":\"2026-11-17T11:00:00Z\"}]}";
    private static final String SURVIVAL_WITH_BLUEPRINT_LIST_JSON = "{\"persistent_servers\":[{\"persistent_server_id\":\"" + SURVIVAL_ID + "\","
            + "\"name\":\"survival\",\"source\":{\"type\":\"blueprint\",\"blueprint\":\"survival-blueprint\"}}]}";
    private static final String WRITE_RESPONSE_JSON = "{\"persistent_server_id\":\"" + SURVIVAL_ID + "\",\"name\":\"survival\","
            + "\"type\":\"SERVER\",\"max_players\":30,\"properties\":{\"motd\":\"hello\"}}";

    private volatile boolean sendsRevisionHeaders = true;
    private volatile String persistentServerListJson = PERSISTENT_SERVER_LIST_JSON;
    private LocalControllerWithCopy localController;
    private NetworkCopySynchronizer synchronizer;
    private PersistentServerApiImpl api;

    @BeforeEach
    void startControllerAndSynchronizer() throws IOException {
        localController = new LocalControllerWithCopy(NETWORK_ID, PersistentServerApiImplCopyTest::buildSnapshot, this::respondToApiRoute);
        synchronizer = localController.getSynchronizer();
        api = new PersistentServerApiImpl(buildOptions(), new NoOpQueryCache(), ApiClients.create(buildOptions()), Runnable::run, synchronizer);
    }

    @AfterEach
    void stopController() throws IOException {
        localController.close();
    }

    @Test
    void findPersistentServerByIdAnswersFromTheCopy() throws InterruptedException {
        localController.receive("pulse", buildPulseAtRevision5());

        Optional<PersistentServer> persistentServer = api.findPersistentServerById(CREATIVE_ID).join();

        assertEquals(CREATIVE_ID, persistentServer.orElseThrow().getPersistentServerId());
        assertEquals(List.of(SNAPSHOT_LOAD), localController.getRequests());
    }

    @Test
    void findPersistentServerByNameAnswersFromTheCopy() throws InterruptedException {
        localController.receive("pulse", buildPulseAtRevision5());

        Optional<PersistentServer> persistentServer = api.findPersistentServerByName("survival").join();

        assertEquals(SURVIVAL_ID, persistentServer.orElseThrow().getPersistentServerId());
        assertEquals(List.of(SNAPSHOT_LOAD), localController.getRequests());
    }

    @Test
    void getAllPersistentServersAnswersFromTheCopy() throws InterruptedException {
        localController.receive("pulse", buildPulseAtRevision5());
        PersistentServerQuery newestOnlyQuery = PersistentServerQuery.create().limit(1);

        List<PersistentServer> persistentServers = api.getAllPersistentServers(newestOnlyQuery).join();

        assertEquals(List.of(CREATIVE_ID), listPersistentServerIds(persistentServers));
        assertEquals(List.of(SNAPSHOT_LOAD), localController.getRequests());
    }

    @Test
    void readAnsweredByTheCopyNeverUsesTheExecutor() throws InterruptedException {
        Executor executorThatFailsTheTest = command -> fail("the read used the executor");
        PersistentServerApiImpl apiWithFailingExecutor = new PersistentServerApiImpl(
                buildOptions(),
                new NoOpQueryCache(),
                ApiClients.create(buildOptions()),
                executorThatFailsTheTest,
                synchronizer
        );
        localController.receive("pulse", buildPulseAtRevision5());

        CompletableFuture<List<PersistentServer>> persistentServers = apiWithFailingExecutor.getAllPersistentServers(null);

        assertTrue(persistentServers.isDone());
        assertEquals(List.of(CREATIVE_ID, SURVIVAL_ID), listPersistentServerIds(persistentServers.join()));
    }

    @Test
    void aRefusedQueryFailsItsFutureOverHttpAndFromTheCopyWithoutARequest() throws InterruptedException {
        PersistentServerQuery zeroLimitQuery = PersistentServerQuery.create().limit(0);

        List<CompletableFuture<?>> httpFutures = runEachRefusedRead(zeroLimitQuery);
        localController.receive("pulse", buildPulseAtRevision5());
        List<CompletableFuture<?>> copyFutures = runEachRefusedRead(zeroLimitQuery);

        httpFutures.forEach(PersistentServerApiImplCopyTest::assertInvalidRequest);
        copyFutures.forEach(PersistentServerApiImplCopyTest::assertInvalidRequest);
        assertEquals(List.of(SNAPSHOT_LOAD), localController.getRequests());
    }

    @Test
    void lookupOfAPersistentServerTheCopyLacksFindsNothingWithoutAskingTheController() throws InterruptedException {
        localController.receive("pulse", buildPulseAtRevision5());
        persistentServerListJson = SKYBLOCK_LIST_JSON;

        Optional<PersistentServer> persistentServerFoundById = api.findPersistentServerById(SKYBLOCK_ID).join();
        Optional<PersistentServer> persistentServerFoundByName = api.findPersistentServerByName("skyblock").join();

        assertEquals(Optional.empty(), persistentServerFoundById);
        assertEquals(Optional.empty(), persistentServerFoundByName);
        assertEquals(List.of(SNAPSHOT_LOAD), localController.getRequests());
    }

    @Test
    void lookupThatMissesInTheCopyIgnoresAnEntryCachedBeforeTheCopyAnswered() throws InterruptedException {
        PersistentServerApiImpl cachingApi = new PersistentServerApiImpl(
                buildOptions(),
                new QueryCacheImpl(CacheConfig.DEFAULT),
                ApiClients.create(buildOptions()),
                Runnable::run,
                synchronizer
        );
        persistentServerListJson = SKYBLOCK_LIST_JSON;
        cachingApi.findPersistentServerById(SKYBLOCK_ID).join();
        localController.receive("pulse", buildPulseAtRevision5());
        persistentServerListJson = "{\"persistent_servers\":[]}";

        Optional<PersistentServer> found = cachingApi.findPersistentServerById(SKYBLOCK_ID).join();

        assertEquals(Optional.empty(), found);
    }

    @Test
    void aQueryChangedAfterTheCallKeepsItsFiltersInTheRequest() {
        List<Runnable> heldTasks = new ArrayList<>();
        PersistentServerApiImpl apiWithHeldExecutor = new PersistentServerApiImpl(
                buildOptions(),
                new NoOpQueryCache(),
                ApiClients.create(buildOptions()),
                heldTasks::add,
                synchronizer
        );
        PersistentServerQuery query = PersistentServerQuery.create().filterByTags("main").filterByActive(true).limit(5);

        CompletableFuture<List<PersistentServer>> persistentServers = apiWithHeldExecutor.getAllPersistentServers(query);
        query.filterByTags("hub").filterByActive(false).limit(9);
        heldTasks.forEach(Runnable::run);

        assertEquals(List.of(SURVIVAL_ID), listPersistentServerIds(persistentServers.join()));
        assertEquals(List.of(PERSISTENT_SERVER_LIST_READ), localController.getRequests());
        HttpUrl requestUrl = localController.getRequestUrls().getFirst();
        assertEquals("main", requestUrl.queryParameter("tags"));
        assertEquals("true", requestUrl.queryParameter("active"));
        assertEquals("5", requestUrl.queryParameter("limit"));
    }

    @Test
    void withoutACopyEachReadAsksTheController() {
        PersistentServerApiImpl apiWithoutCopy = new PersistentServerApiImpl(
                buildOptions(),
                new NoOpQueryCache(),
                ApiClients.create(buildOptions()),
                Runnable::run,
                new NetworkCopySynchronizer(new OkHttpClient(), localController.getControllerUrl(), NETWORK_ID, "network-password")
        );

        Optional<PersistentServer> persistentServerFoundById = apiWithoutCopy.findPersistentServerById(SURVIVAL_ID).join();
        Optional<PersistentServer> persistentServerFoundByName = apiWithoutCopy.findPersistentServerByName("survival").join();
        List<PersistentServer> allPersistentServers = apiWithoutCopy.getAllPersistentServers(null).join();

        assertEquals(SURVIVAL_ID, persistentServerFoundById.orElseThrow().getPersistentServerId());
        assertEquals(SURVIVAL_ID, persistentServerFoundByName.orElseThrow().getPersistentServerId());
        assertEquals(List.of(SURVIVAL_ID), listPersistentServerIds(allPersistentServers));
        List<String> expectedRequests = List.of(PERSISTENT_SERVER_LIST_READ, PERSISTENT_SERVER_LIST_READ, PERSISTENT_SERVER_LIST_READ);
        assertEquals(expectedRequests, localController.getRequests());
    }

    @Test
    void readAfterTheCopyStopsAnsweringDoesNotReturnAPersistentServerListCachedBeforeTheCopyAnswered() throws InterruptedException {
        PersistentServerApiImpl cachingApi = new PersistentServerApiImpl(
                buildOptions(),
                new QueryCacheImpl(CacheConfig.DEFAULT),
                ApiClients.create(buildOptions()),
                Runnable::run,
                synchronizer
        );
        cachingApi.getAllPersistentServers(null).join();
        localController.receive("pulse", buildPulseAtRevision5());
        cachingApi.getAllPersistentServers(null).join();
        persistentServerListJson = SKYBLOCK_LIST_JSON;
        synchronizer.stopAnsweringUntilNextPulseLoads();

        List<PersistentServer> persistentServers = cachingApi.getAllPersistentServers(null).join();

        assertEquals(List.of(SKYBLOCK_ID), listPersistentServerIds(persistentServers));
    }

    @Test
    void createPersistentServerReturnsOnceABatchBringsItsRevision() throws InterruptedException {
        localController.receive("pulse", buildPulseAtRevision5());
        FutureTask<PersistentServer> creation = new FutureTask<>(() -> api.createPersistentServer(buildCreateRequest()).join());
        Thread writer = Thread.ofPlatform().start(creation);

        localController.receiveOnceWaitingForARevision(writer, PERSISTENT_SERVER_CREATE, buildBatchToRevision6());

        PersistentServer createdPersistentServer = assertTimeout(Duration.ofSeconds(2), () -> creation.get());
        assertEquals(SURVIVAL_ID, createdPersistentServer.getPersistentServerId());
        assertEquals(6, synchronizer.findAnsweringContents().revision());
    }

    @Test
    void updatePersistentServerReturnsOnceABatchBringsItsRevision() throws InterruptedException {
        localController.receive("pulse", buildPulseAtRevision5());
        FutureTask<PersistentServer> update = new FutureTask<>(() ->
                api.updatePersistentServer(SURVIVAL_ID, buildUpdateRequest()).join());
        Thread writer = Thread.ofPlatform().start(update);

        localController.receiveOnceWaitingForARevision(writer, PERSISTENT_SERVER_UPDATE, buildBatchToRevision6());

        PersistentServer updatedPersistentServer = assertTimeout(Duration.ofSeconds(2), () -> update.get());
        assertEquals(Integer.valueOf(30), updatedPersistentServer.getMaxPlayers());
        assertEquals(6, synchronizer.findAnsweringContents().revision());
    }

    @Test
    void deletePersistentServerReturnsOnceABatchBringsItsRevision() throws InterruptedException {
        localController.receive("pulse", buildPulseAtRevision5());
        FutureTask<Void> deletion = new FutureTask<>(() -> api.deletePersistentServer(SURVIVAL_ID).join());
        Thread writer = Thread.ofPlatform().start(deletion);

        localController.receiveOnceWaitingForARevision(writer, PERSISTENT_SERVER_DELETE, buildBatchToRevision6());

        assertTimeout(Duration.ofSeconds(2), () -> deletion.get());
        assertEquals(6, synchronizer.findAnsweringContents().revision());
    }

    @Test
    void deletePersistentServerWaitsForItsRevisionAlsoWhenItsBlueprintCannotBeDeleted() throws InterruptedException {
        localController.receive("pulse", buildPulseAtRevision5());
        persistentServerListJson = SURVIVAL_WITH_BLUEPRINT_LIST_JSON;
        FutureTask<Void> deletion = new FutureTask<>(() -> api.deletePersistentServer(SURVIVAL_ID).join());
        Thread writer = Thread.ofPlatform().start(deletion);

        localController.receiveOnceWaitingForARevision(writer, PERSISTENT_SERVER_DELETE, buildBatchToRevision6());

        assertTimeout(Duration.ofSeconds(2), () -> writer.join());
        assertThrows(ExecutionException.class, deletion::get);
        assertEquals(6, synchronizer.findAnsweringContents().revision());
        assertTrue(localController.getRequests().contains(BLUEPRINT_DELETE));
    }

    @Test
    void updatePersistentServerPropertiesReturnsOnceABatchBringsItsRevision() throws InterruptedException {
        localController.receive("pulse", buildPulseAtRevision5());
        FutureTask<Map<String, Object>> update = new FutureTask<>(() ->
                api.updatePersistentServerProperties(SURVIVAL_ID, Map.of("motd", "hello")).join());
        Thread writer = Thread.ofPlatform().start(update);

        localController.receiveOnceWaitingForARevision(writer, PERSISTENT_SERVER_PROPERTIES_UPDATE, buildBatchToRevision6());

        Map<String, Object> properties = assertTimeout(Duration.ofSeconds(2), () -> update.get());
        assertEquals(Map.of("motd", "hello"), properties);
        assertEquals(6, synchronizer.findAnsweringContents().revision());
    }

    @Test
    void deletePersistentServerPropertiesReturnsOnceABatchBringsItsRevision() throws InterruptedException {
        localController.receive("pulse", buildPulseAtRevision5());
        FutureTask<Map<String, Object>> deletion = new FutureTask<>(() ->
                api.deletePersistentServerProperties(SURVIVAL_ID, List.of("motd")).join());
        Thread writer = Thread.ofPlatform().start(deletion);

        localController.receiveOnceWaitingForARevision(writer, PERSISTENT_SERVER_PROPERTIES_DELETE, buildBatchToRevision6());

        assertTimeout(Duration.ofSeconds(2), () -> deletion.get());
        assertEquals(6, synchronizer.findAnsweringContents().revision());
    }

    @Test
    void writesWithoutRevisionHeadersDoNotWaitAndKeepTheCopySilent() throws InterruptedException {
        localController.receive("pulse", buildPulseAtRevision5());
        sendsRevisionHeaders = false;

        assertTimeout(Duration.ofSeconds(2), this::runEachWrite);

        assertNull(synchronizer.findAnsweringContents());
    }

    private List<CompletableFuture<?>> runEachRefusedRead(PersistentServerQuery refusedQuery) {
        return assertDoesNotThrow(() -> List.of(
                api.getAllPersistentServers(refusedQuery),
                api.getAllPersistentServers(PersistentServerQuery.create().filterByTags("main", " hub")),
                api.findPersistentServerByName("survival,archive"),
                api.getPersistentServerByName(" ")
        ));
    }

    private void runEachWrite() {
        api.createPersistentServer(buildCreateRequest()).join();
        api.updatePersistentServer(SURVIVAL_ID, buildUpdateRequest()).join();
        api.deletePersistentServer(SURVIVAL_ID).join();
        api.updatePersistentServerProperties(SURVIVAL_ID, Map.of("motd", "hello")).join();
        api.deletePersistentServerProperties(SURVIVAL_ID, List.of("motd")).join();
    }

    private MockResponse respondToApiRoute(String route) {
        if (route.equals(PERSISTENT_SERVER_LIST_READ)) {
            return buildJsonResponse(persistentServerListJson);
        }
        if (route.equals(BLUEPRINT_DELETE)) {
            return buildJsonResponse("{}").setResponseCode(400);
        }
        MockResponse writeResponse = buildJsonResponse(WRITE_RESPONSE_JSON);
        if (sendsRevisionHeaders) {
            // The case the controller's Go server sends.
            writeResponse.setHeader("X-Sc-State-History", "1");
            writeResponse.setHeader("X-Sc-State-Revision", "6");
        }
        return writeResponse;
    }

    private static CreatePersistentServerRequest buildCreateRequest() {
        return CreatePersistentServerRequest.builder()
                .name("survival")
                .type(GroupServerType.SERVER)
                .build();
    }

    private static UpdatePersistentServerRequest buildUpdateRequest() {
        return UpdatePersistentServerRequest.builder()
                .maxPlayers(30)
                .build();
    }

    private static MockResponse buildJsonResponse(String body) {
        return new MockResponse()
                .setHeader("Content-Type", "application/json")
                .setBody(body);
    }

    private static NetworkState buildSnapshot() {
        return NetworkState.newBuilder()
                .setHistoryId(1)
                .setRevision(5)
                .addPersistentServers(buildStatePersistentServer(SURVIVAL_ID, "survival", "2026-11-17T09:00:00Z"))
                .addPersistentServers(buildStatePersistentServer(CREATIVE_ID, "creative", "2026-11-17T10:00:00Z"))
                .build();
    }

    private static void assertInvalidRequest(CompletableFuture<?> future) {
        CompletionException failure = assertThrows(CompletionException.class, future::join);
        CloudApiException refusal = assertInstanceOf(CloudApiException.class, failure.getCause());
        assertEquals(CloudApiException.Reason.INVALID_REQUEST, refusal.getReason());
    }

    private static List<String> listPersistentServerIds(List<PersistentServer> persistentServers) {
        List<String> ids = new ArrayList<>();
        for (PersistentServer persistentServer : persistentServers) {
            ids.add(persistentServer.getPersistentServerId());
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
