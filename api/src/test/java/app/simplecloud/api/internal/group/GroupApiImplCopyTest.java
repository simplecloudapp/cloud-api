package app.simplecloud.api.internal.group;

import app.simplecloud.api.CloudApiException;
import app.simplecloud.api.CloudApiOptions;
import app.simplecloud.api.cache.CacheConfig;
import app.simplecloud.api.group.CreateGroupRequest;
import app.simplecloud.api.group.Group;
import app.simplecloud.api.group.GroupQuery;
import app.simplecloud.api.group.GroupServerType;
import app.simplecloud.api.group.UpdateGroupRequest;
import app.simplecloud.api.internal.cache.NoOpQueryCache;
import app.simplecloud.api.internal.cache.QueryCacheImpl;
import app.simplecloud.api.internal.networkcopy.LocalControllerWithCopy;
import app.simplecloud.api.internal.networkcopy.NetworkCopySynchronizer;
import app.simplecloud.api.internal.web.ApiClients;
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
import static app.simplecloud.api.internal.networkcopy.StateMessages.buildStateServerGroup;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTimeout;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

class GroupApiImplCopyTest {

    private static final String NETWORK_ID = "0d000000-0000-4000-8000-000000000001";
    private static final String LOBBY_GROUP_ID = "0a000000-0000-4000-8000-000000000301";
    private static final String GAME_GROUP_ID = "0a000000-0000-4000-8000-000000000302";
    private static final String SNAPSHOT_LOAD = "GET /v0/network-state";
    private static final String GROUP_LIST_READ = "GET /v0/server-groups";
    private static final String GROUP_CREATE = "POST /v0/server-groups";
    private static final String GROUP_UPDATE = "PATCH /v0/server-groups";
    private static final String GROUP_DELETE = "DELETE /v0/server-groups";
    private static final String GROUP_PROPERTIES_UPDATE = "PATCH /v0/server-groups/properties";
    private static final String GROUP_PROPERTIES_DELETE = "DELETE /v0/server-groups/properties";
    private static final String EVENT_GROUP_ID = "0a000000-0000-4000-8000-000000000303";
    private static final String BLUEPRINT_DELETE = "DELETE /v0/blueprints";
    private static final String GROUP_LIST_JSON = "{\"server_groups\":[{\"server_group_id\":\"" + LOBBY_GROUP_ID + "\","
            + "\"name\":\"lobby\",\"created_at\":\"2026-11-17T09:00:00Z\"}]}";
    private static final String EVENT_GROUP_LIST_JSON = "{\"server_groups\":[{\"server_group_id\":\"" + EVENT_GROUP_ID + "\","
            + "\"name\":\"event\",\"created_at\":\"2026-11-17T11:00:00Z\"}]}";
    private static final String LOBBY_WITH_BLUEPRINT_LIST_JSON = "{\"server_groups\":[{\"server_group_id\":\"" + LOBBY_GROUP_ID + "\","
            + "\"name\":\"lobby\",\"source\":{\"type\":\"blueprint\",\"blueprint\":\"lobby-blueprint\"}}]}";
    private static final String WRITE_RESPONSE_JSON = "{\"server_group_id\":\"" + LOBBY_GROUP_ID + "\",\"name\":\"lobby\","
            + "\"type\":\"SERVER\",\"properties\":{\"motd\":\"hello\"}}";

    private volatile boolean sendsRevisionHeaders = true;
    private volatile String groupListJson = GROUP_LIST_JSON;
    private LocalControllerWithCopy localController;
    private NetworkCopySynchronizer synchronizer;
    private GroupApiImpl api;

    @BeforeEach
    void startControllerAndSynchronizer() throws IOException {
        localController = new LocalControllerWithCopy(NETWORK_ID, GroupApiImplCopyTest::buildSnapshot, this::respondToApiRoute);
        synchronizer = localController.getSynchronizer();
        api = new GroupApiImpl(buildOptions(), new NoOpQueryCache(), ApiClients.create(buildOptions()), Runnable::run, synchronizer);
    }

    @AfterEach
    void stopController() throws IOException {
        localController.close();
    }

    @Test
    void findGroupByIdAnswersFromTheCopy() throws InterruptedException {
        localController.receive("pulse", buildPulseAtRevision5());

        Optional<Group> group = api.findGroupById(GAME_GROUP_ID).join();

        assertEquals(GAME_GROUP_ID, group.orElseThrow().getServerGroupId());
        assertEquals(List.of(SNAPSHOT_LOAD), localController.getRequests());
    }

    @Test
    void findGroupByNameAnswersFromTheCopy() throws InterruptedException {
        localController.receive("pulse", buildPulseAtRevision5());

        Optional<Group> group = api.findGroupByName("lobby").join();

        assertEquals(LOBBY_GROUP_ID, group.orElseThrow().getServerGroupId());
        assertEquals(List.of(SNAPSHOT_LOAD), localController.getRequests());
    }

    @Test
    void getAllGroupsAnswersFromTheCopy() throws InterruptedException {
        localController.receive("pulse", buildPulseAtRevision5());
        GroupQuery newestOnlyQuery = GroupQuery.create().limit(1);

        List<Group> groups = api.getAllGroups(newestOnlyQuery).join();

        assertEquals(List.of(GAME_GROUP_ID), listGroupIds(groups));
        assertEquals(List.of(SNAPSHOT_LOAD), localController.getRequests());
    }

    @Test
    void readAnsweredByTheCopyNeverUsesTheExecutor() throws InterruptedException {
        Executor executorThatFailsTheTest = command -> fail("the read used the executor");
        GroupApiImpl apiWithFailingExecutor = new GroupApiImpl(
                buildOptions(),
                new NoOpQueryCache(),
                ApiClients.create(buildOptions()),
                executorThatFailsTheTest,
                synchronizer
        );
        localController.receive("pulse", buildPulseAtRevision5());

        CompletableFuture<List<Group>> groups = apiWithFailingExecutor.getAllGroups(null);

        assertTrue(groups.isDone());
        assertEquals(List.of(GAME_GROUP_ID, LOBBY_GROUP_ID), listGroupIds(groups.join()));
    }

    @Test
    void aRefusedQueryFailsItsFutureOverHttpAndFromTheCopyWithoutARequest() throws InterruptedException {
        GroupQuery zeroLimitQuery = GroupQuery.create().limit(0);

        List<CompletableFuture<?>> httpFutures = runEachRefusedRead(zeroLimitQuery);
        localController.receive("pulse", buildPulseAtRevision5());
        List<CompletableFuture<?>> copyFutures = runEachRefusedRead(zeroLimitQuery);

        httpFutures.forEach(GroupApiImplCopyTest::assertInvalidRequest);
        copyFutures.forEach(GroupApiImplCopyTest::assertInvalidRequest);
        assertEquals(List.of(SNAPSHOT_LOAD), localController.getRequests());
    }

    @Test
    void lookupOfAGroupTheCopyLacksFindsNothingWithoutAskingTheController() throws InterruptedException {
        localController.receive("pulse", buildPulseAtRevision5());
        groupListJson = EVENT_GROUP_LIST_JSON;

        Optional<Group> groupFoundById = api.findGroupById(EVENT_GROUP_ID).join();
        Optional<Group> groupFoundByName = api.findGroupByName("event").join();

        assertEquals(Optional.empty(), groupFoundById);
        assertEquals(Optional.empty(), groupFoundByName);
        assertEquals(List.of(SNAPSHOT_LOAD), localController.getRequests());
    }

    @Test
    void lookupThatMissesInTheCopyIgnoresAnEntryCachedBeforeTheCopyAnswered() throws InterruptedException {
        GroupApiImpl cachingApi = new GroupApiImpl(
                buildOptions(),
                new QueryCacheImpl(CacheConfig.DEFAULT),
                ApiClients.create(buildOptions()),
                Runnable::run,
                synchronizer
        );
        groupListJson = EVENT_GROUP_LIST_JSON;
        cachingApi.findGroupById(EVENT_GROUP_ID).join();
        localController.receive("pulse", buildPulseAtRevision5());
        groupListJson = "{\"server_groups\":[]}";

        Optional<Group> found = cachingApi.findGroupById(EVENT_GROUP_ID).join();

        assertEquals(Optional.empty(), found);
    }

    @Test
    void aQueryChangedAfterTheCallKeepsItsFiltersInTheRequest() {
        List<Runnable> heldTasks = new ArrayList<>();
        GroupApiImpl apiWithHeldExecutor = new GroupApiImpl(
                buildOptions(),
                new NoOpQueryCache(),
                ApiClients.create(buildOptions()),
                heldTasks::add,
                synchronizer
        );
        GroupQuery query = GroupQuery.create().filterByType(GroupServerType.SERVER).filterByTag("hub").limit(5);

        CompletableFuture<List<Group>> groups = apiWithHeldExecutor.getAllGroups(query);
        query.filterByType(null).filterByTag("minigame").limit(9);
        heldTasks.forEach(Runnable::run);

        assertEquals(List.of(LOBBY_GROUP_ID), listGroupIds(groups.join()));
        assertEquals(List.of(GROUP_LIST_READ), localController.getRequests());
        HttpUrl requestUrl = localController.getRequestUrls().getFirst();
        assertEquals("SERVER", requestUrl.queryParameter("type"));
        assertEquals("hub", requestUrl.queryParameter("tags"));
        assertEquals("5", requestUrl.queryParameter("limit"));
    }

    @Test
    void withoutACopyEachReadAsksTheController() {
        GroupApiImpl apiWithoutCopy = new GroupApiImpl(
                buildOptions(),
                new NoOpQueryCache(),
                ApiClients.create(buildOptions()),
                Runnable::run,
                new NetworkCopySynchronizer(new OkHttpClient(), localController.getControllerUrl(), NETWORK_ID, "network-password")
        );

        Optional<Group> groupFoundById = apiWithoutCopy.findGroupById(LOBBY_GROUP_ID).join();
        Optional<Group> groupFoundByName = apiWithoutCopy.findGroupByName("lobby").join();
        List<Group> allGroups = apiWithoutCopy.getAllGroups(null).join();

        assertEquals(LOBBY_GROUP_ID, groupFoundById.orElseThrow().getServerGroupId());
        assertEquals(LOBBY_GROUP_ID, groupFoundByName.orElseThrow().getServerGroupId());
        assertEquals(List.of(LOBBY_GROUP_ID), listGroupIds(allGroups));
        assertEquals(List.of(GROUP_LIST_READ, GROUP_LIST_READ, GROUP_LIST_READ), localController.getRequests());
    }

    @Test
    void readAfterTheCopyStopsAnsweringDoesNotReturnAGroupListCachedBeforeTheCopyAnswered() throws InterruptedException {
        GroupApiImpl cachingApi = new GroupApiImpl(
                buildOptions(),
                new QueryCacheImpl(CacheConfig.DEFAULT),
                ApiClients.create(buildOptions()),
                Runnable::run,
                synchronizer
        );
        cachingApi.getAllGroups(null).join();
        localController.receive("pulse", buildPulseAtRevision5());
        cachingApi.getAllGroups(null).join();
        groupListJson = EVENT_GROUP_LIST_JSON;
        synchronizer.stopAnsweringUntilNextPulseLoads();

        List<Group> groups = cachingApi.getAllGroups(null).join();

        assertEquals(List.of(EVENT_GROUP_ID), listGroupIds(groups));
    }

    @Test
    void createGroupReturnsOnceABatchBringsItsRevision() throws InterruptedException {
        localController.receive("pulse", buildPulseAtRevision5());
        FutureTask<Group> creation = new FutureTask<>(() -> api.createGroup(buildCreateRequest()).join());
        Thread writer = Thread.ofPlatform().start(creation);

        localController.receiveOnceWaitingForARevision(writer, GROUP_CREATE, buildBatchToRevision6());

        Group createdGroup = assertTimeout(Duration.ofSeconds(2), () -> creation.get());
        assertEquals(LOBBY_GROUP_ID, createdGroup.getServerGroupId());
        assertEquals(6, synchronizer.findAnsweringContents().revision());
    }

    @Test
    void updateGroupReturnsOnceABatchBringsItsRevision() throws InterruptedException {
        localController.receive("pulse", buildPulseAtRevision5());
        FutureTask<Group> update = new FutureTask<>(() -> api.updateGroup(LOBBY_GROUP_ID, buildUpdateRequest()).join());
        Thread writer = Thread.ofPlatform().start(update);

        localController.receiveOnceWaitingForARevision(writer, GROUP_UPDATE, buildBatchToRevision6());

        Group updatedGroup = assertTimeout(Duration.ofSeconds(2), () -> update.get());
        assertEquals(LOBBY_GROUP_ID, updatedGroup.getServerGroupId());
        assertEquals(6, synchronizer.findAnsweringContents().revision());
    }

    @Test
    void deleteGroupReturnsOnceABatchBringsItsRevision() throws InterruptedException {
        localController.receive("pulse", buildPulseAtRevision5());
        FutureTask<Void> deletion = new FutureTask<>(() -> api.deleteGroup(LOBBY_GROUP_ID).join());
        Thread writer = Thread.ofPlatform().start(deletion);

        localController.receiveOnceWaitingForARevision(writer, GROUP_DELETE, buildBatchToRevision6());

        assertTimeout(Duration.ofSeconds(2), () -> deletion.get());
        assertEquals(6, synchronizer.findAnsweringContents().revision());
    }

    @Test
    void deleteGroupWaitsForItsRevisionAlsoWhenItsBlueprintCannotBeDeleted() throws InterruptedException {
        localController.receive("pulse", buildPulseAtRevision5());
        groupListJson = LOBBY_WITH_BLUEPRINT_LIST_JSON;
        FutureTask<Void> deletion = new FutureTask<>(() -> api.deleteGroup(LOBBY_GROUP_ID).join());
        Thread writer = Thread.ofPlatform().start(deletion);

        localController.receiveOnceWaitingForARevision(writer, GROUP_DELETE, buildBatchToRevision6());

        assertTimeout(Duration.ofSeconds(2), () -> writer.join());
        assertThrows(ExecutionException.class, deletion::get);
        assertEquals(6, synchronizer.findAnsweringContents().revision());
        assertTrue(localController.getRequests().contains(BLUEPRINT_DELETE));
    }

    @Test
    void updateGroupPropertiesReturnsOnceABatchBringsItsRevision() throws InterruptedException {
        localController.receive("pulse", buildPulseAtRevision5());
        FutureTask<Map<String, Object>> update = new FutureTask<>(() ->
                api.updateGroupProperties(LOBBY_GROUP_ID, Map.of("motd", "hello")).join());
        Thread writer = Thread.ofPlatform().start(update);

        localController.receiveOnceWaitingForARevision(writer, GROUP_PROPERTIES_UPDATE, buildBatchToRevision6());

        Map<String, Object> properties = assertTimeout(Duration.ofSeconds(2), () -> update.get());
        assertEquals(Map.of("motd", "hello"), properties);
        assertEquals(6, synchronizer.findAnsweringContents().revision());
    }

    @Test
    void deleteGroupPropertiesReturnsOnceABatchBringsItsRevision() throws InterruptedException {
        localController.receive("pulse", buildPulseAtRevision5());
        FutureTask<Map<String, Object>> deletion = new FutureTask<>(() ->
                api.deleteGroupProperties(LOBBY_GROUP_ID, List.of("motd")).join());
        Thread writer = Thread.ofPlatform().start(deletion);

        localController.receiveOnceWaitingForARevision(writer, GROUP_PROPERTIES_DELETE, buildBatchToRevision6());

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

    private List<CompletableFuture<?>> runEachRefusedRead(GroupQuery refusedQuery) {
        return assertDoesNotThrow(() -> List.of(
                api.getAllGroups(refusedQuery),
                api.getAllGroups(GroupQuery.create().filterByTag("hub,minigame")),
                api.findGroupByName("lobby "),
                api.getGroupByName("")
        ));
    }

    private void runEachWrite() {
        api.createGroup(buildCreateRequest()).join();
        api.updateGroup(LOBBY_GROUP_ID, buildUpdateRequest()).join();
        api.deleteGroup(LOBBY_GROUP_ID).join();
        api.updateGroupProperties(LOBBY_GROUP_ID, Map.of("motd", "hello")).join();
        api.deleteGroupProperties(LOBBY_GROUP_ID, List.of("motd")).join();
    }

    private MockResponse respondToApiRoute(String route) {
        if (route.equals(GROUP_LIST_READ)) {
            return buildJsonResponse(groupListJson);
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

    private static CreateGroupRequest buildCreateRequest() {
        return CreateGroupRequest.builder()
                .name("lobby")
                .type(GroupServerType.SERVER)
                .build();
    }

    private static UpdateGroupRequest buildUpdateRequest() {
        return UpdateGroupRequest.builder()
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
                .addServerGroups(buildStateServerGroup(LOBBY_GROUP_ID, "lobby", "2026-11-17T09:00:00Z"))
                .addServerGroups(buildStateServerGroup(GAME_GROUP_ID, "game", "2026-11-17T10:00:00Z"))
                .build();
    }

    private static void assertInvalidRequest(CompletableFuture<?> future) {
        CompletionException failure = assertThrows(CompletionException.class, future::join);
        CloudApiException refusal = assertInstanceOf(CloudApiException.class, failure.getCause());
        assertEquals(CloudApiException.Reason.INVALID_REQUEST, refusal.getReason());
    }

    private static List<String> listGroupIds(List<Group> groups) {
        List<String> ids = new ArrayList<>();
        for (Group group : groups) {
            ids.add(group.getServerGroupId());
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
