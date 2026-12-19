package app.simplecloud.api.internal.persistentserver;

import app.simplecloud.api.CloudApiException;
import app.simplecloud.api.CloudApiOptions;
import app.simplecloud.api.blueprint.CreateBlueprintRequest;
import app.simplecloud.api.group.GroupServerType;
import app.simplecloud.api.internal.cache.NoOpQueryCache;
import app.simplecloud.api.internal.networkcopy.CopiesOffSynchronizer;
import app.simplecloud.api.internal.networkcopy.FakeStateController;
import app.simplecloud.api.internal.networkcopy.NatsNetworkCopySynchronizer;
import app.simplecloud.api.internal.networkcopy.NetworkCopySynchronizer;
import app.simplecloud.api.persistentserver.CreatePersistentServerRequest;
import app.simplecloud.api.persistentserver.PersistentServer;
import app.simplecloud.api.persistentserver.PersistentServerQuery;
import app.simplecloud.api.persistentserver.UpdatePersistentServerRequest;
import app.simplecloud.api.web.ApiException;
import app.simplecloud.api.web.ApiResponse;
import app.simplecloud.api.web.apis.BlueprintsApi;
import app.simplecloud.api.web.apis.PersistentServersApi;
import app.simplecloud.api.web.models.ModelsCreateBlueprintRequest;
import app.simplecloud.api.web.models.ModelsCreateBlueprintResponse;
import app.simplecloud.api.web.models.ModelsCreatePersistentServerRequest;
import app.simplecloud.api.web.models.ModelsCreatePersistentServerResponse;
import app.simplecloud.api.web.models.ModelsListPersistentServersResponse;
import app.simplecloud.api.web.models.ModelsPatchPersistentServerRequest;
import app.simplecloud.api.web.models.ModelsPersistentServerSummary;
import app.simplecloud.api.web.models.ModelsSourceConfig;
import app.simplecloud.api.web.models.ModelsUpdatePersistentServerRequest;
import app.simplecloud.api.web.models.ModelsUpdatePersistentServerResponse;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.atomic.AtomicInteger;

import static app.simplecloud.api.internal.networkcopy.TestStates.CREATED_AT_MICROS;
import static app.simplecloud.api.internal.networkcopy.TestStates.id;
import static app.simplecloud.api.internal.networkcopy.TestStates.persistentServer;
import static app.simplecloud.api.internal.networkcopy.TestStates.snapshot;
import static app.simplecloud.api.internal.networkcopy.TestStates.uuid;
import static build.buf.gen.simplecloud.controller.v2.StateCopyMode.STATE_COPY_MODE_ANSWER;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PersistentServerApiImplTest {

    private static final String PERSISTENT_SERVER_ID = "6f1c2d3e-4a5b-4c6d-8e7f-901234567890";

    @Test
    void getPersistentServerById_usesControllerIdFilter() {
        AtomicInteger order = new AtomicInteger();
        FakePersistentServersApi persistentServersApi = new FakePersistentServersApi(order);
        PersistentServerApiImpl api = new PersistentServerApiImpl(options(), new NoOpQueryCache(), persistentServersApi, new FakeBlueprintsApi(order), new CopiesOffSynchronizer());

        api.getPersistentServerById(PERSISTENT_SERVER_ID).join();

        assertEquals(PERSISTENT_SERVER_ID, persistentServersApi.lastPersistentServerId);
        assertEquals(null, persistentServersApi.lastName);
    }

    @Test
    void getPersistentServerByName_usesControllerNameFilter() {
        AtomicInteger order = new AtomicInteger();
        FakePersistentServersApi persistentServersApi = new FakePersistentServersApi(order);
        PersistentServerApiImpl api = new PersistentServerApiImpl(options(), new NoOpQueryCache(), persistentServersApi, new FakeBlueprintsApi(order), new CopiesOffSynchronizer());

        api.getPersistentServerByName("Lobby-1").join();

        assertEquals(null, persistentServersApi.lastPersistentServerId);
        assertEquals("Lobby-1", persistentServersApi.lastName);
    }

    @Test
    void createPersistentServer_inlineBlueprint_usesCreateResponseWithoutRefetch() {
        AtomicInteger order = new AtomicInteger();
        FakeBlueprintsApi blueprintsApi = new FakeBlueprintsApi(order);
        FakePersistentServersApi persistentServersApi = new FakePersistentServersApi(order);
        PersistentServerApiImpl api = new PersistentServerApiImpl(options(), new NoOpQueryCache(), persistentServersApi, blueprintsApi, new CopiesOffSynchronizer());

        CreatePersistentServerRequest request = CreatePersistentServerRequest.builder()
                .name("Lobby-1")
                .serverhostId("host-1")
                .type(GroupServerType.SERVER)
                .createBlueprint(CreateBlueprintRequest.builder().build())
                .build();

        PersistentServer persistentServer = api.createPersistentServer(request).join();

        assertEquals(1, blueprintsApi.postCalls);
        assertEquals(1, persistentServersApi.postCalls);
        assertTrue(blueprintsApi.postOrder < persistentServersApi.postOrder);
        assertEquals(0, persistentServersApi.getCalls, "successful create should not do a follow-up GET");
        assertEquals("Lobby-1", blueprintsApi.lastCreateRequest.getName());
        assertEquals("bp-1", persistentServersApi.lastCreateRequest.getSource().getBlueprint());
        assertEquals(ModelsSourceConfig.TypeEnum.BLUEPRINT, persistentServersApi.lastCreateRequest.getSource().getType());
        assertNotNull(persistentServer.getSource());
        assertEquals("bp-1", persistentServer.getSource().getBlueprint());
    }

    @Test
    void createPersistentServer_appliesDashboardDefaults() {
        AtomicInteger order = new AtomicInteger();
        FakeBlueprintsApi blueprintsApi = new FakeBlueprintsApi(order);
        FakePersistentServersApi persistentServersApi = new FakePersistentServersApi(order);
        PersistentServerApiImpl api = new PersistentServerApiImpl(options(), new NoOpQueryCache(), persistentServersApi, blueprintsApi, new CopiesOffSynchronizer());

        CreatePersistentServerRequest request = CreatePersistentServerRequest.builder()
                .name("Proxy-1")
                .createBlueprint(CreateBlueprintRequest.builder()
                        .configurator("velocity")
                        .serverSoftware("velocity")
                        .build())
                .build();

        api.createPersistentServer(request).join();

        assertEquals("Proxy-1", blueprintsApi.lastCreateRequest.getName());
        assertEquals(List.of("internal/setup"), blueprintsApi.lastCreateRequest.getWorkflowSteps());
        assertEquals("java", blueprintsApi.lastCreateRequest.getRuntimeConfig().getType());
        assertEquals("21", blueprintsApi.lastCreateRequest.getRuntimeConfig().getWith().get("version"));
        assertEquals(ModelsCreatePersistentServerRequest.TypeEnum.SERVER, persistentServersApi.lastCreateRequest.getType());
        assertEquals(Integer.valueOf(50), persistentServersApi.lastCreateRequest.getMaxPlayers());
        assertEquals(Boolean.TRUE, persistentServersApi.lastCreateRequest.getActive());
        assertEquals(List.of("Proxy-1"), persistentServersApi.lastCreateRequest.getTags());
        assertEquals(Map.of(), persistentServersApi.lastCreateRequest.getProperties());
        assertEquals(List.of("internal/setup"), persistentServersApi.lastCreateRequest.getWorkflows().getWhen().getStart());
        assertEquals(List.of("internal/cleanup"), persistentServersApi.lastCreateRequest.getWorkflows().getWhen().getStop());
        assertEquals(List.of("default/backup", "default/copy-to-template"), persistentServersApi.lastCreateRequest.getWorkflows().getManual());
    }

    @Test
    void createPersistentServer_inlineBlueprint_resolvesServerUrlFromManifest() {
        AtomicInteger order = new AtomicInteger();
        FakeBlueprintsApi blueprintsApi = new FakeBlueprintsApi(order);
        FakePersistentServersApi persistentServersApi = new FakePersistentServersApi(order);
        PersistentServerApiImpl api = new PersistentServerApiImpl(
                options(),
                new NoOpQueryCache(),
                persistentServersApi,
                blueprintsApi,
                request -> {
                    if ("velocity".equals(request.getServerSoftware()) && "3.4.0-SNAPSHOT".equals(request.getSoftwareVersion())) {
                        return "https://example.com/velocity-3.4.0-SNAPSHOT.jar";
                    }
                    return null;
                }, new CopiesOffSynchronizer()
        );

        CreatePersistentServerRequest request = CreatePersistentServerRequest.builder()
                .name("Proxy-1")
                .createBlueprint(CreateBlueprintRequest.builder()
                        .serverSoftware("velocity")
                        .softwareVersion("3.4.0-SNAPSHOT")
                        .build())
                .build();

        api.createPersistentServer(request).join();

        assertEquals("https://example.com/velocity-3.4.0-SNAPSHOT.jar", blueprintsApi.lastCreateRequest.getServerUrl());
    }

    @Test
    void createPersistentServer_httpFailure_rollsBackInlineBlueprint() {
        AtomicInteger order = new AtomicInteger();
        FakeBlueprintsApi blueprintsApi = new FakeBlueprintsApi(order);
        FakePersistentServersApi persistentServersApi = new FakePersistentServersApi(order);
        persistentServersApi.postFailure = new ApiException(400, "bad request");

        PersistentServerApiImpl api = new PersistentServerApiImpl(options(), new NoOpQueryCache(), persistentServersApi, blueprintsApi, new CopiesOffSynchronizer());
        CreatePersistentServerRequest request = CreatePersistentServerRequest.builder()
                .name("Lobby-1")
                .createBlueprint(CreateBlueprintRequest.builder().build())
                .build();

        CompletionException failure = assertThrows(CompletionException.class, () -> api.createPersistentServer(request).join());

        assertInstanceOf(RuntimeException.class, failure.getCause());
        assertEquals(List.of("bp-1"), blueprintsApi.deletedBlueprintIds);
        assertEquals(0, persistentServersApi.getCalls, "HTTP failures should roll back directly without reconciliation");
    }

    @Test
    void createPersistentServer_httpFailure_surfacesRollbackFailure() {
        AtomicInteger order = new AtomicInteger();
        FakeBlueprintsApi blueprintsApi = new FakeBlueprintsApi(order);
        FakePersistentServersApi persistentServersApi = new FakePersistentServersApi(order);
        persistentServersApi.postFailure = new ApiException(400, "bad request");
        blueprintsApi.deleteFailure = new ApiException(403, "delete forbidden");

        PersistentServerApiImpl api = new PersistentServerApiImpl(options(), new NoOpQueryCache(), persistentServersApi, blueprintsApi, new CopiesOffSynchronizer());
        CreatePersistentServerRequest request = CreatePersistentServerRequest.builder()
                .name("Lobby-1")
                .createBlueprint(CreateBlueprintRequest.builder().build())
                .build();

        CompletionException failure = assertThrows(CompletionException.class, () -> api.createPersistentServer(request).join());

        assertEquals("Failed to create persistent server and rollback inline blueprint bp-1", failure.getCause().getMessage());
        assertSame(persistentServersApi.postFailure, failure.getCause().getCause());
        assertArrayEquals(new Throwable[]{blueprintsApi.deleteFailure}, failure.getCause().getSuppressed());
        assertArrayEquals(new Throwable[]{blueprintsApi.deleteFailure}, persistentServersApi.postFailure.getSuppressed());
    }

    @Test
    void createPersistentServer_http5xx_rollsBackBlueprintWhenReconciliationFindsNoServer() {
        AtomicInteger order = new AtomicInteger();
        FakeBlueprintsApi blueprintsApi = new FakeBlueprintsApi(order);
        FakePersistentServersApi persistentServersApi = new FakePersistentServersApi(order);
        persistentServersApi.postFailure = new ApiException(500, "controller unavailable");

        PersistentServerApiImpl api = new PersistentServerApiImpl(options(), new NoOpQueryCache(), persistentServersApi, blueprintsApi, new CopiesOffSynchronizer());
        CreatePersistentServerRequest request = CreatePersistentServerRequest.builder()
                .name("Lobby-1")
                .createBlueprint(CreateBlueprintRequest.builder().build())
                .build();

        CompletionException failure = assertThrows(CompletionException.class, () -> api.createPersistentServer(request).join());

        assertInstanceOf(RuntimeException.class, failure.getCause());
        assertEquals(3, persistentServersApi.getCalls);
        assertEquals(List.of("bp-1"), blueprintsApi.deletedBlueprintIds);
    }

    @Test
    void updatePersistentServer_partialRequest_usesPatch() {
        AtomicInteger order = new AtomicInteger();
        FakePersistentServersApi persistentServersApi = new FakePersistentServersApi(order);
        PersistentServerApiImpl api = new PersistentServerApiImpl(options(), new NoOpQueryCache(), persistentServersApi, new FakeBlueprintsApi(order), new CopiesOffSynchronizer());

        PersistentServer persistentServer = api.updatePersistentServer(
                PERSISTENT_SERVER_ID,
                UpdatePersistentServerRequest.builder()
                        .active(true)
                        .build()
        ).join();

        assertEquals(1, persistentServersApi.patchCalls);
        assertEquals(0, persistentServersApi.putCalls);
        assertEquals(Boolean.TRUE, persistentServersApi.lastPatchRequest.getActive());
        assertNull(persistentServersApi.lastPatchRequest.getType());
        assertNull(persistentServersApi.lastPatchRequest.getName());
        assertEquals(PERSISTENT_SERVER_ID, persistentServer.getPersistentServerId());
    }

    @Test
    void deletePersistentServer_deletesReferencedBlueprintAfterServer() {
        AtomicInteger order = new AtomicInteger();
        FakeBlueprintsApi blueprintsApi = new FakeBlueprintsApi(order);
        FakePersistentServersApi persistentServersApi = new FakePersistentServersApi(order);
        persistentServersApi.listResponse = listResponseWithPersistentServer("bp-1");
        PersistentServerApiImpl api = new PersistentServerApiImpl(options(), new NoOpQueryCache(), persistentServersApi, blueprintsApi, new CopiesOffSynchronizer());

        api.deletePersistentServer(PERSISTENT_SERVER_ID).join();

        assertEquals(1, persistentServersApi.deleteCalls);
        assertEquals(List.of("bp-1"), blueprintsApi.deletedBlueprintIds);
        assertTrue(persistentServersApi.deleteOrder < blueprintsApi.deleteOrder);
    }

    @Test
    void deletePersistentServer_withoutReferencedBlueprint_onlyDeletesServer() {
        AtomicInteger order = new AtomicInteger();
        FakeBlueprintsApi blueprintsApi = new FakeBlueprintsApi(order);
        FakePersistentServersApi persistentServersApi = new FakePersistentServersApi(order);
        PersistentServerApiImpl api = new PersistentServerApiImpl(options(), new NoOpQueryCache(), persistentServersApi, blueprintsApi, new CopiesOffSynchronizer());

        api.deletePersistentServer(PERSISTENT_SERVER_ID).join();

        assertEquals(1, persistentServersApi.deleteCalls);
        assertEquals(List.of(), blueprintsApi.deletedBlueprintIds);
    }

    @Test
    void readsPersistentServersFromTheCopyWithTheControllersFiltersOrderAndLimit() {
        AtomicInteger order = new AtomicInteger();
        FakePersistentServersApi persistentServersApi = new FakePersistentServersApi(order);
        String serverhostId = id(10);
        FakeStateController controller = new FakeStateController();
        controller.answerLoad(snapshot(STATE_COPY_MODE_ANSWER, 1)
                .addPersistentServers(persistentServer(id(1), "survival").addTags("pvp")
                        .setServerhostId(uuid(serverhostId)).setCreatedAtMicros(CREATED_AT_MICROS + 2))
                .addPersistentServers(persistentServer(id(2), "creative").addTags("build")
                        .setCreatedAtMicros(CREATED_AT_MICROS + 1))
                .addPersistentServers(persistentServer(id(3), "skyblock").addTags("pvp").setActive(false)
                        .setCreatedAtMicros(CREATED_AT_MICROS))
                .build());
        NatsNetworkCopySynchronizer synchronizer = controller.startSynchronizer();
        try {
            synchronizer.awaitStartup().join();
            PersistentServerApiImpl api = new PersistentServerApiImpl(
                    options(), new NoOpQueryCache(), persistentServersApi, new FakeBlueprintsApi(order), synchronizer);

            assertEquals(List.of("survival", "creative"), persistentServerNames(api.getAllPersistentServers(
                    PersistentServerQuery.create().filterByTags("pvp", "build").filterByActive(true)).join()));
            assertEquals(List.of("survival"), persistentServerNames(api.getAllPersistentServers(
                    PersistentServerQuery.create().filterByServerhostId(serverhostId.toUpperCase())).join()));
            assertEquals(List.of("survival", "creative"), persistentServerNames(
                    api.getAllPersistentServers(PersistentServerQuery.create().limit(2)).join()));
            assertEquals(id(3), api.getPersistentServerByName("skyblock").join().getPersistentServerId());
            assertTrue(api.findPersistentServerById(id(9)).join().isEmpty());
            assertEquals(0, persistentServersApi.getCalls);
        } finally {
            synchronizer.close();
        }
    }

    @Test
    void rejectsInvalidPersistentServerFiltersWhetherTheCopyAnswersOrNot() {
        AtomicInteger order = new AtomicInteger();
        FakePersistentServersApi persistentServersApi = new FakePersistentServersApi(order);
        FakeStateController controller = new FakeStateController();
        controller.answerLoad(snapshot(STATE_COPY_MODE_ANSWER, 1).build());
        NatsNetworkCopySynchronizer answering = controller.startSynchronizer();
        try {
            answering.awaitStartup().join();
            for (NetworkCopySynchronizer synchronizer : List.of(new CopiesOffSynchronizer(), answering)) {
                PersistentServerApiImpl api = new PersistentServerApiImpl(
                        options(), new NoOpQueryCache(), persistentServersApi, new FakeBlueprintsApi(order), synchronizer);

                assertInvalidRequest(api.getAllPersistentServers(PersistentServerQuery.create().limit(0)));
                assertInvalidRequest(api.getAllPersistentServers(PersistentServerQuery.create().limit(501)));
                assertInvalidRequest(api.getAllPersistentServers(PersistentServerQuery.create().filterByTags("pvp,build")));
                assertInvalidRequest(api.getAllPersistentServers(PersistentServerQuery.create().filterByTags(" ")));
                assertInvalidRequest(api.getAllPersistentServers(
                        PersistentServerQuery.create().filterByServerhostId("serverhost-1")));
                assertInvalidRequest(api.findPersistentServerByName("survival\n"));
            }
        } finally {
            answering.close();
        }
        assertEquals(0, persistentServersApi.getCalls);
    }

    private static void assertInvalidRequest(CompletableFuture<?> read) {
        CompletionException failure = assertThrows(CompletionException.class, read::join);
        CloudApiException cause = assertInstanceOf(CloudApiException.class, failure.getCause());
        assertEquals(CloudApiException.Reason.INVALID_REQUEST, cause.getReason());
    }

    private static List<String> persistentServerNames(List<PersistentServer> persistentServers) {
        return persistentServers.stream().map(PersistentServer::getName).toList();
    }

    private static CloudApiOptions options() {
        return CloudApiOptions.builder()
                .controllerUrl("http://localhost")
                .networkId("test-network")
                .networkSecret("test-secret")
                .disableCache()
                .build();
    }

    private static ModelsListPersistentServersResponse listResponseWithPersistentServer(String blueprintId) {
        ModelsSourceConfig source = new ModelsSourceConfig();
        source.setType(ModelsSourceConfig.TypeEnum.BLUEPRINT);
        source.setBlueprint(blueprintId);

        ModelsPersistentServerSummary summary = new ModelsPersistentServerSummary();
        summary.setPersistentServerId(PERSISTENT_SERVER_ID);
        summary.setName("Lobby-1");
        summary.setSource(source);

        ModelsListPersistentServersResponse response = new ModelsListPersistentServersResponse();
        response.setPersistentServers(List.of(summary));
        return response;
    }

    private static final class FakeBlueprintsApi extends BlueprintsApi {
        private final AtomicInteger order;
        private int postCalls;
        private int postOrder;
        private int deleteOrder;
        private ModelsCreateBlueprintRequest lastCreateRequest;
        private ApiException deleteFailure;
        private final List<String> deletedBlueprintIds = new ArrayList<>();

        private FakeBlueprintsApi(AtomicInteger order) {
            this.order = order;
        }

        @Override
        public ModelsCreateBlueprintResponse createBlueprint(String xNetworkID,
                                                              ModelsCreateBlueprintRequest request) {
            postCalls++;
            postOrder = order.incrementAndGet();
            lastCreateRequest = request;

            ModelsCreateBlueprintResponse response = new ModelsCreateBlueprintResponse();
            response.setBlueprintId("bp-1");
            response.setName(lastCreateRequest.getName());
            response.setCreatedAt("2026-04-22T00:00:00Z");
            response.setUpdatedAt("2026-04-22T00:00:00Z");
            return response;
        }

        @Override
        public app.simplecloud.api.web.models.ModelsDeleteBlueprintResponse deleteBlueprint(String xNetworkID,
                                                                                                String blueprintId) throws ApiException {
            deleteOrder = order.incrementAndGet();
            deletedBlueprintIds.add(blueprintId);
            if (deleteFailure != null) {
                throw deleteFailure;
            }
            return new app.simplecloud.api.web.models.ModelsDeleteBlueprintResponse();
        }
    }

    private static final class FakePersistentServersApi extends PersistentServersApi {
        private final AtomicInteger order;
        private int postCalls;
        private int patchCalls;
        private int putCalls;
        private int postOrder;
        private int getCalls;
        private int deleteCalls;
        private int deleteOrder;
        private String lastPersistentServerId;
        private String lastName;
        private ModelsCreatePersistentServerRequest lastCreateRequest;
        private ModelsPatchPersistentServerRequest lastPatchRequest;
        private ApiException postFailure;
        private ModelsListPersistentServersResponse listResponse = listResponseWithPersistentServer(null);

        private FakePersistentServersApi(AtomicInteger order) {
            this.order = order;
        }

        @Override
        public ApiResponse<app.simplecloud.api.web.models.ModelsDeletePersistentServerResponse> deletePersistentServerWithHttpInfo(
                String xNetworkID,
                String persistentServerId
        ) {
            deleteCalls++;
            deleteOrder = order.incrementAndGet();
            return new ApiResponse<>(200, Map.of(), new app.simplecloud.api.web.models.ModelsDeletePersistentServerResponse());
        }

        @Override
        public ApiResponse<ModelsCreatePersistentServerResponse> createPersistentServerWithHttpInfo(
                String xNetworkID,
                ModelsCreatePersistentServerRequest request
        ) throws ApiException {
            postCalls++;
            postOrder = order.incrementAndGet();
            lastCreateRequest = request;
            if (postFailure != null) {
                throw postFailure;
            }

            ModelsCreatePersistentServerResponse response = new ModelsCreatePersistentServerResponse();
            response.setPersistentServerId(PERSISTENT_SERVER_ID);
            response.setName(lastCreateRequest.getName());
            response.setType(lastCreateRequest.getType().getValue());
            response.setMinMemory(lastCreateRequest.getMinMemory());
            response.setMaxMemory(lastCreateRequest.getMaxMemory());
            response.setMaxPlayers(lastCreateRequest.getMaxPlayers());
            response.setActive(lastCreateRequest.getActive());
            response.setPriority(lastCreateRequest.getPriority());
            response.setPlayerCount(0);
            response.setServerhostId(lastCreateRequest.getServerhostId());
            response.setSource(lastCreateRequest.getSource());
            response.setWorkflows(lastCreateRequest.getWorkflows());
            response.setProperties(lastCreateRequest.getProperties());
            response.setTags(lastCreateRequest.getTags());
            response.setCreatedAt("2026-04-22T00:00:00Z");
            response.setUpdatedAt("2026-04-22T00:00:00Z");
            return new ApiResponse<>(201, Map.of(), response);
        }

        @Override
        public ApiResponse<ModelsUpdatePersistentServerResponse> patchPersistentServerWithHttpInfo(
                String xNetworkID,
                String persistentServerId,
                ModelsPatchPersistentServerRequest request
        ) {
            patchCalls++;
            lastPatchRequest = request;
            return new ApiResponse<>(200, Map.of(), new ModelsUpdatePersistentServerResponse());
        }

        @Override
        public ModelsUpdatePersistentServerResponse updatePersistentServer(String xNetworkID,
                                                                            String persistentServerId,
                                                                            ModelsUpdatePersistentServerRequest request) {
            putCalls++;
            return new ModelsUpdatePersistentServerResponse();
        }

        @Override
        public ModelsListPersistentServersResponse listPersistentServers(String xNetworkID,
                                                                          String persistentServerId,
                                                                          String name,
                                                                          String type,
                                                                          String tags,
                                                                          Boolean active,
                                                                          String sourceType,
                                                                          String blueprintId,
                                                                          String serverhostId,
                                                                          Integer limit,
                                                                          Integer offset) {
            getCalls++;
            lastPersistentServerId = persistentServerId;
            lastName = name;
            return listResponse;
        }
    }
}
