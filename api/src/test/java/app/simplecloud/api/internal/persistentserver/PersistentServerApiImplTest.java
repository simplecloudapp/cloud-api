package app.simplecloud.api.internal.persistentserver;

import app.simplecloud.api.CloudApiException;
import app.simplecloud.api.CloudApiOptions;
import app.simplecloud.api.blueprint.CreateBlueprintRequest;
import app.simplecloud.api.group.GroupServerType;
import app.simplecloud.api.group.SourceConfig;
import app.simplecloud.api.group.SourceType;
import app.simplecloud.api.internal.blueprint.OwnedBlueprints;
import app.simplecloud.api.internal.blueprint.ServerUrlResolver;
import app.simplecloud.api.internal.cache.NoOpQueryCache;
import app.simplecloud.api.persistentserver.CreatePersistentServerRequest;
import app.simplecloud.api.persistentserver.PersistentServer;
import app.simplecloud.api.persistentserver.UpdatePersistentServerRequest;
import app.simplecloud.api.web.ApiException;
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

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ForkJoinPool;
import java.util.concurrent.atomic.AtomicInteger;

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
        PersistentServerApiImpl api = persistentServerApi(persistentServersApi, new FakeBlueprintsApi(order));

        api.getPersistentServerById(PERSISTENT_SERVER_ID).join();

        assertEquals(PERSISTENT_SERVER_ID, persistentServersApi.lastPersistentServerId);
        assertEquals(null, persistentServersApi.lastName);
    }

    @Test
    void getPersistentServerByName_usesControllerNameFilter() {
        AtomicInteger order = new AtomicInteger();
        FakePersistentServersApi persistentServersApi = new FakePersistentServersApi(order);
        PersistentServerApiImpl api = persistentServerApi(persistentServersApi, new FakeBlueprintsApi(order));

        api.getPersistentServerByName("Lobby-1").join();

        assertEquals(null, persistentServersApi.lastPersistentServerId);
        assertEquals("Lobby-1", persistentServersApi.lastName);
    }

    @Test
    void createPersistentServer_inlineBlueprint_usesCreateResponseWithoutRefetch() {
        AtomicInteger order = new AtomicInteger();
        FakeBlueprintsApi blueprintsApi = new FakeBlueprintsApi(order);
        FakePersistentServersApi persistentServersApi = new FakePersistentServersApi(order);
        PersistentServerApiImpl api = persistentServerApi(persistentServersApi, blueprintsApi);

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
        PersistentServerApiImpl api = persistentServerApi(persistentServersApi, blueprintsApi);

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
        ServerUrlResolver manifest = (software, version) -> {
            if ("velocity".equals(software) && "3.4.0-SNAPSHOT".equals(version)) {
                return "https://example.com/velocity-3.4.0-SNAPSHOT.jar";
            }
            return null;
        };
        PersistentServerApiImpl api = new PersistentServerApiImpl(
                options(),
                new NoOpQueryCache(),
                persistentServersApi,
                new OwnedBlueprints(options(), blueprintsApi, manifest),
                ForkJoinPool.commonPool()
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

        PersistentServerApiImpl api = persistentServerApi(persistentServersApi, blueprintsApi);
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

        PersistentServerApiImpl api = persistentServerApi(persistentServersApi, blueprintsApi);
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

        PersistentServerApiImpl api = persistentServerApi(persistentServersApi, blueprintsApi);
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
    void createPersistentServer_transportFailure_keepsBlueprintWhenServerAlreadyExists() {
        AtomicInteger order = new AtomicInteger();
        FakeBlueprintsApi blueprintsApi = new FakeBlueprintsApi(order);
        FakePersistentServersApi persistentServersApi = new FakePersistentServersApi(order);
        persistentServersApi.postFailure = new ApiException("timeout", new IOException("timeout"), 0, null, null);
        persistentServersApi.listResponse = listResponseWithPersistentServer("bp-1");

        PersistentServerApiImpl api = persistentServerApi(persistentServersApi, blueprintsApi);
        CreatePersistentServerRequest request = CreatePersistentServerRequest.builder()
                .name("Lobby-1")
                .createBlueprint(CreateBlueprintRequest.builder().build())
                .build();

        CompletionException failure = assertThrows(CompletionException.class, () -> api.createPersistentServer(request).join());

        assertSame(persistentServersApi.postFailure, failure.getCause().getCause());
        assertEquals(1, persistentServersApi.getCalls);
        assertEquals(List.of(), blueprintsApi.deletedBlueprintIds);
    }

    @Test
    void createPersistentServer_http5xx_keepsBlueprintWhenReconciliationFails() {
        AtomicInteger order = new AtomicInteger();
        FakeBlueprintsApi blueprintsApi = new FakeBlueprintsApi(order);
        FakePersistentServersApi persistentServersApi = new FakePersistentServersApi(order);
        persistentServersApi.postFailure = new ApiException(500, "controller unavailable");
        persistentServersApi.listFailure = new ApiException(503, "still unavailable");

        PersistentServerApiImpl api = persistentServerApi(persistentServersApi, blueprintsApi);
        CreatePersistentServerRequest request = CreatePersistentServerRequest.builder()
                .name("Lobby-1")
                .createBlueprint(CreateBlueprintRequest.builder().build())
                .build();

        CompletionException failure = assertThrows(CompletionException.class, () -> api.createPersistentServer(request).join());

        Throwable[] suppressed = persistentServersApi.postFailure.getSuppressed();
        assertSame(persistentServersApi.postFailure, failure.getCause().getCause());
        assertEquals(1, suppressed.length);
        assertInstanceOf(CloudApiException.class, suppressed[0]);
        assertSame(persistentServersApi.listFailure, suppressed[0].getCause());
        assertEquals(1, persistentServersApi.getCalls);
        assertEquals(List.of(), blueprintsApi.deletedBlueprintIds);
    }

    @Test
    void createPersistentServer_withoutInlineBlueprint_sendsRequestedSourceAndNeverTouchesBlueprints() {
        AtomicInteger order = new AtomicInteger();
        FakeBlueprintsApi blueprintsApi = new FakeBlueprintsApi(order);
        FakePersistentServersApi persistentServersApi = new FakePersistentServersApi(order);
        persistentServersApi.postFailure = new ApiException(500, "controller unavailable");

        PersistentServerApiImpl api = persistentServerApi(persistentServersApi, blueprintsApi);
        CreatePersistentServerRequest request = CreatePersistentServerRequest.builder()
                .name("Lobby-1")
                .source(SourceConfig.builder().type(SourceType.BLUEPRINT).blueprint("bp-existing").build())
                .build();

        CompletionException failure = assertThrows(CompletionException.class, () -> api.createPersistentServer(request).join());

        assertEquals("bp-existing", persistentServersApi.lastCreateRequest.getSource().getBlueprint());
        assertEquals(ModelsSourceConfig.TypeEnum.BLUEPRINT, persistentServersApi.lastCreateRequest.getSource().getType());
        assertSame(persistentServersApi.postFailure, failure.getCause().getCause());
        assertEquals(0, blueprintsApi.postCalls);
        assertEquals(List.of(), blueprintsApi.deletedBlueprintIds);
        assertEquals(0, persistentServersApi.getCalls);
    }

    @Test
    void updatePersistentServer_partialRequest_usesPatch() {
        AtomicInteger order = new AtomicInteger();
        FakePersistentServersApi persistentServersApi = new FakePersistentServersApi(order);
        PersistentServerApiImpl api = persistentServerApi(persistentServersApi, new FakeBlueprintsApi(order));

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
        PersistentServerApiImpl api = persistentServerApi(persistentServersApi, blueprintsApi);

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
        PersistentServerApiImpl api = persistentServerApi(persistentServersApi, blueprintsApi);

        api.deletePersistentServer(PERSISTENT_SERVER_ID).join();

        assertEquals(1, persistentServersApi.deleteCalls);
        assertEquals(List.of(), blueprintsApi.deletedBlueprintIds);
    }

    private static PersistentServerApiImpl persistentServerApi(PersistentServersApi persistentServersApi, BlueprintsApi blueprintsApi) {
        return new PersistentServerApiImpl(
                options(),
                new NoOpQueryCache(),
                persistentServersApi,
                new OwnedBlueprints(options(), blueprintsApi),
                ForkJoinPool.commonPool()
        );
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
        private ApiException listFailure;
        private ModelsListPersistentServersResponse listResponse = listResponseWithPersistentServer(null);

        private FakePersistentServersApi(AtomicInteger order) {
            this.order = order;
        }

        @Override
        public app.simplecloud.api.web.models.ModelsDeletePersistentServerResponse deletePersistentServer(String xNetworkID,
                                                                                                               String persistentServerId) {
            deleteCalls++;
            deleteOrder = order.incrementAndGet();
            return new app.simplecloud.api.web.models.ModelsDeletePersistentServerResponse();
        }

        @Override
        public ModelsCreatePersistentServerResponse createPersistentServer(String xNetworkID,
                                                                            ModelsCreatePersistentServerRequest request) throws ApiException {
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
            return response;
        }

        @Override
        public ModelsUpdatePersistentServerResponse patchPersistentServer(String xNetworkID,
                                                                              String persistentServerId,
                                                                              ModelsPatchPersistentServerRequest request) {
            patchCalls++;
            lastPatchRequest = request;
            return new ModelsUpdatePersistentServerResponse().persistentServerId(persistentServerId);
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
                                                                          Integer offset) throws ApiException {
            getCalls++;
            lastPersistentServerId = persistentServerId;
            lastName = name;
            if (listFailure != null) {
                throw listFailure;
            }
            return listResponse;
        }
    }
}
