package app.simplecloud.api.internal.server;

import app.simplecloud.api.CloudApiException;
import app.simplecloud.api.CloudApiOptions;
import app.simplecloud.api.group.GroupServerType;
import app.simplecloud.api.internal.cache.NoOpQueryCache;
import app.simplecloud.api.internal.networkcopy.CopiesOffSynchronizer;
import app.simplecloud.api.internal.networkcopy.FakeStateController;
import app.simplecloud.api.internal.networkcopy.NatsNetworkCopySynchronizer;
import app.simplecloud.api.internal.networkcopy.NetworkCopySynchronizer;
import app.simplecloud.api.server.Server;
import app.simplecloud.api.server.ServerQuery;
import app.simplecloud.api.server.ServerState;
import app.simplecloud.api.web.ApiResponse;
import app.simplecloud.api.web.apis.ServersApi;
import app.simplecloud.api.web.models.ModelsListServersResponse;
import app.simplecloud.api.web.models.ModelsPatchPropertiesRequest;
import app.simplecloud.api.web.models.ModelsPatchPropertiesResponse;
import app.simplecloud.api.web.models.ModelsServerSummary;
import build.buf.gen.simplecloud.controller.v2.NetworkState;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;

import static app.simplecloud.api.internal.networkcopy.TestStates.HISTORY;
import static app.simplecloud.api.internal.networkcopy.TestStates.batch;
import static app.simplecloud.api.internal.networkcopy.TestStates.group;
import static app.simplecloud.api.internal.networkcopy.TestStates.id;
import static app.simplecloud.api.internal.networkcopy.TestStates.json;
import static app.simplecloud.api.internal.networkcopy.TestStates.persistentServer;
import static app.simplecloud.api.internal.networkcopy.TestStates.pulse;
import static app.simplecloud.api.internal.networkcopy.TestStates.server;
import static app.simplecloud.api.internal.networkcopy.TestStates.snapshot;
import static app.simplecloud.api.internal.networkcopy.TestStates.uuid;
import static build.buf.gen.simplecloud.controller.v2.StateCopyMode.STATE_COPY_MODE_ANSWER;
import static build.buf.gen.simplecloud.controller.v2.StateCopyMode.STATE_COPY_MODE_OFF;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ServerApiImplTest {

    private static final String LOBBY_ID = id(1);
    private static final String SURVIVAL_ID = id(2);
    private static final String SERVERHOST_ID = id(3);

    private final FakeStateController controller = new FakeStateController();
    private final FakeServersApi serversApi = new FakeServersApi();
    private final ExecutorService executor = Executors.newCachedThreadPool();
    private final List<NatsNetworkCopySynchronizer> synchronizers = new ArrayList<>();

    @AfterEach
    void stop() {
        synchronizers.forEach(NatsNetworkCopySynchronizer::close);
        executor.shutdownNow();
    }

    @Test
    void readsFromTheCopyWhileItAnswersAndOverHttpOtherwise() {
        ServerApiImpl api = serverApi(answeringCopyOf(snapshot(STATE_COPY_MODE_ANSWER, 1)
                .addServers(server(id(10)))
                .build()));

        assertEquals(id(10), api.getServerById(id(10)).join().getServerId());
        assertEquals(0, serversApi.listCalls.get());

        controller.publishPulse(pulse(STATE_COPY_MODE_OFF, 1).build());
        serversApi.servers = List.of(serverSummary(id(10)));

        assertEquals(id(10), api.getServerById(id(10)).join().getServerId());
        assertEquals(1, serversApi.listCalls.get());
    }

    @Test
    void aWriteCompletesOnceTheCopyShowsItAndOtherReadsGoOnFromTheCopyMeanwhile() throws Exception {
        NetworkState.Builder network = snapshot(STATE_COPY_MODE_ANSWER, 1);
        for (int i = 0; i <= 50; i++) {
            network.addServers(server(id(100 + i)));
        }
        ServerApiImpl api = serverApi(answeringCopyOf(network.build()));
        String writtenId = id(100);
        serversApi.writeHeaders = Map.of(
                "x-sc-state-history", List.of(Long.toUnsignedString(HISTORY)),
                "x-sc-state-revision", List.of("2"));

        CompletableFuture<Map<String, Object>> write = api.updateServerProperties(writtenId, Map.of("motd", "hello"));

        assertThrows(TimeoutException.class, () -> write.get(200, TimeUnit.MILLISECONDS));
        long readsStartNanos = System.nanoTime();
        for (int i = 1; i <= 50; i++) {
            Server other = api.getServerById(id(100 + i)).get(1, TimeUnit.SECONDS);
            assertEquals(id(100 + i), other.getServerId());
        }
        assertTrue(System.nanoTime() - readsStartNanos < Duration.ofSeconds(1).toNanos());
        assertTrue(api.getServerById(writtenId).join().getProperties().isEmpty());
        assertFalse(write.isDone());

        controller.publishBatch(batch(1, 2)
                .addServers(server(writtenId).setPropertiesJson(json("{\"motd\":\"hello\"}")))
                .build());

        Map<String, Object> written = write.get(1, TimeUnit.SECONDS);
        assertEquals("hello", api.getServerById(writtenId).join().getProperties().get("motd"));
        assertEquals(0, serversApi.listCalls.get());
        assertThrows(UnsupportedOperationException.class, () -> written.put("motd", "changed"));
    }

    @Test
    void rejectsInvalidFiltersBeforeAnyRequestWhetherTheCopyAnswersOrNot() {
        List<NetworkCopySynchronizer> paths = List.of(
                new CopiesOffSynchronizer(),
                answeringCopyOf(snapshot(STATE_COPY_MODE_ANSWER, 1).build()));
        List<Supplier<ServerQuery>> invalidQueries = List.of(
                () -> ServerQuery.create().sortBy("name"),
                () -> ServerQuery.create().sortBy("state").sortOrder("up"),
                () -> ServerQuery.create().filterByServerGroupName("lobby,survival"),
                () -> ServerQuery.create().filterByServerGroupName(" lobby"),
                () -> ServerQuery.create().filterByServerGroupName(""),
                () -> ServerQuery.create().filterByServerGroupTags("main\0"),
                () -> ServerQuery.create().filterByServerGroupId("lobby"),
                () -> ServerQuery.create().filterByServerhostId("not-a-uuid"),
                () -> ServerQuery.create().filterByState(ServerState.UNKNOWN_STATE),
                () -> ServerQuery.create().filterByServerGroupType(GroupServerType.UNKNOWN_SERVER),
                () -> ServerQuery.create().filterByNumericalId(1, null));

        for (NetworkCopySynchronizer path : paths) {
            ServerApiImpl api = serverApi(path);
            for (Supplier<ServerQuery> query : invalidQueries) {
                assertInvalidRequest(api.getAllServers(query.get()));
            }
            assertInvalidRequest(api.getServersByGroup("lobby "));
            assertInvalidRequest(api.findServerByNumericalId("", 1));
        }
        assertEquals(0, serversApi.listCalls.get());
    }

    @Test
    void readsWithTheFilterAsItWasWhenTheReadStarted() throws Exception {
        ServerApiImpl api = serverApi(startSynchronizer());
        ServerQuery query = ServerQuery.create().filterByServerGroupName("lobby");

        CompletableFuture<List<Server>> servers = api.getAllServers(query);
        query.filterByServerGroupName("survival");
        controller.answerLoad(snapshot(STATE_COPY_MODE_ANSWER, 1)
                .addServerGroups(group(LOBBY_ID, "lobby"))
                .addPersistentServers(persistentServer(SURVIVAL_ID, "survival"))
                .addServers(server(id(10)).setServerGroupId(uuid(LOBBY_ID)))
                .addServers(server(id(11)).setPersistentServerId(uuid(SURVIVAL_ID)))
                .build());

        assertEquals(List.of(id(10)), serverIds(servers.get(1, TimeUnit.SECONDS)));
        assertEquals(0, serversApi.listCalls.get());
    }

    @Test
    void matchesFiltersAsTheControllerForServersOfGroupsAndOfPersistentServers() {
        ServerApiImpl api = serverApi(answeringCopyOf(snapshot(STATE_COPY_MODE_ANSWER, 1)
                .addServerGroups(group(LOBBY_ID, "lobby").addTags("main").setType("SERVER"))
                .addPersistentServers(persistentServer(SURVIVAL_ID, "survival").addTags("pvp").setType("PROXY"))
                .addServers(server(id(10)).setServerGroupId(uuid(LOBBY_ID)).setServerhostId(uuid(SERVERHOST_ID)))
                .addServers(server(id(11)).setServerGroupId(uuid(LOBBY_ID)))
                .addServers(server(id(12)).setPersistentServerId(uuid(SURVIVAL_ID)))
                .build()));

        assertEquals(List.of(id(12)), serverIds(api.getServersByGroup("survival").join()));
        assertEquals(List.of(id(12)),
                serverIds(api.getAllServers(ServerQuery.create().filterByServerGroupTags("pvp", "other")).join()));
        ServerQuery proxies = ServerQuery.create().filterByServerGroupType(GroupServerType.PROXY);
        assertEquals(List.of(id(12)), serverIds(api.getAllServers(proxies).join()));
        assertEquals(List.of(id(10)),
                serverIds(api.getAllServers(ServerQuery.create().filterByServerhostId(SERVERHOST_ID)).join()));
        assertEquals(List.of(id(10), id(11), id(12)),
                serverIds(api.getAllServers(ServerQuery.create().filterByServerGroupName("lobby", "survival")).join()));
        assertEquals(List.of(id(10), id(11)),
                serverIds(api.getAllServers(ServerQuery.create().filterByServerGroupId(LOBBY_ID)).join()));
        assertEquals(List.of(id(12)),
                serverIds(api.getAllServers(ServerQuery.create().filterByPersistentServerId(SURVIVAL_ID)).join()));
        assertEquals(0, serversApi.listCalls.get());
    }

    @Test
    void sortsByAFieldAndKeepsTheDefaultOrderAmongEqualValues() {
        ServerApiImpl api = serverApi(answeringCopyOf(snapshot(STATE_COPY_MODE_ANSWER, 1)
                .addServerGroups(group(LOBBY_ID, "lobby"))
                .addServers(server(id(10)).setServerGroupId(uuid(LOBBY_ID)).setNumericalId(1).setState("STARTING"))
                .addServers(server(id(11)).setServerGroupId(uuid(LOBBY_ID)).setNumericalId(2).setState("AVAILABLE"))
                .addServers(server(id(12)).setServerGroupId(uuid(LOBBY_ID)).setNumericalId(3).setState("STARTING"))
                .addServers(server(id(13)).setServerGroupId(uuid(LOBBY_ID)).setNumericalId(4).setState("AVAILABLE"))
                .build()));

        assertEquals(List.of(id(11), id(13), id(10), id(12)),
                serverIds(api.getAllServers(ServerQuery.create().sortBy("state")).join()));
        assertEquals(List.of(id(10), id(12), id(11), id(13)),
                serverIds(api.getAllServers(ServerQuery.create().sortBy("state").sortOrder("desc")).join()));
    }

    @Test
    @SuppressWarnings("unchecked")
    void serversReadOverHttpHaveReadOnlyProperties() {
        ServerApiImpl api = serverApi(new CopiesOffSynchronizer());
        ModelsServerSummary summary = serverSummary(id(10));
        Map<String, Object> nested = new LinkedHashMap<>();
        nested.put("lines", new ArrayList<>(List.of("hello")));
        Map<String, Object> properties = new LinkedHashMap<>();
        properties.put("motd", nested);
        summary.setProperties(properties);
        serversApi.servers = List.of(summary);

        Map<String, Object> read = api.getServerById(id(10)).join().getProperties();

        Map<String, Object> motd = (Map<String, Object>) read.get("motd");
        assertThrows(UnsupportedOperationException.class, () -> read.put("other", 1));
        assertThrows(UnsupportedOperationException.class, () -> motd.put("other", 1));
        assertThrows(UnsupportedOperationException.class, () -> ((List<Object>) motd.get("lines")).add("other"));
    }

    private ServerApiImpl serverApi(NetworkCopySynchronizer synchronizer) {
        return new ServerApiImpl(options(), new NoOpQueryCache(), serversApi, executor, synchronizer);
    }

    private NetworkCopySynchronizer answeringCopyOf(NetworkState snapshot) {
        controller.answerLoad(snapshot);
        NetworkCopySynchronizer synchronizer = startSynchronizer();
        synchronizer.awaitStartup().join();
        assertTrue(synchronizer.isCopyAnswering());
        return synchronizer;
    }

    private NetworkCopySynchronizer startSynchronizer() {
        NatsNetworkCopySynchronizer synchronizer = controller.startSynchronizer();
        synchronizers.add(synchronizer);
        return synchronizer;
    }

    private static void assertInvalidRequest(CompletableFuture<?> read) {
        CompletionException failure = assertThrows(CompletionException.class, read::join);
        CloudApiException cause = assertInstanceOf(CloudApiException.class, failure.getCause());
        assertEquals(CloudApiException.Reason.INVALID_REQUEST, cause.getReason());
    }

    private static List<String> serverIds(List<Server> servers) {
        return servers.stream().map(Server::getServerId).toList();
    }

    private static ModelsServerSummary serverSummary(String serverId) {
        ModelsServerSummary summary = new ModelsServerSummary();
        summary.setServerId(serverId);
        summary.setNumericalId(1);
        summary.setState(ModelsServerSummary.StateEnum.AVAILABLE);
        return summary;
    }

    private static CloudApiOptions options() {
        return CloudApiOptions.builder()
                .controllerUrl("http://localhost")
                .networkId(FakeStateController.NETWORK_ID)
                .networkSecret("test-secret")
                .disableCache()
                .build();
    }

    private static final class FakeServersApi extends ServersApi {

        private final AtomicInteger listCalls = new AtomicInteger();
        private volatile List<ModelsServerSummary> servers = List.of();
        private volatile Map<String, List<String>> writeHeaders = Map.of();

        @Override
        public ModelsListServersResponse listServers(
                String xNetworkID,
                String serverId,
                String serverGroupId,
                String state,
                String serverhostId,
                String persistentServerId,
                String type,
                String name,
                String tags,
                String numericalId,
                String sortBy,
                String sortOrder,
                Integer limit,
                Integer offset
        ) {
            listCalls.incrementAndGet();
            ModelsListServersResponse response = new ModelsListServersResponse();
            response.setServers(servers);
            return response;
        }

        @Override
        public ApiResponse<ModelsPatchPropertiesResponse> patchServerPropertiesWithHttpInfo(
                String xNetworkID,
                String serverId,
                ModelsPatchPropertiesRequest request
        ) {
            ModelsPatchPropertiesResponse response = new ModelsPatchPropertiesResponse();
            response.setProperties(new LinkedHashMap<>(request.getProperties()));
            return new ApiResponse<>(200, writeHeaders, response);
        }
    }
}
