package app.simplecloud.api.internal.group;

import app.simplecloud.api.CloudApiException;
import app.simplecloud.api.CloudApiOptions;
import app.simplecloud.api.blueprint.CreateBlueprintRequest;
import app.simplecloud.api.blueprint.RuntimeConfig;
import app.simplecloud.api.blueprint.RuntimeType;
import app.simplecloud.api.group.CreateGroupRequest;
import app.simplecloud.api.group.Group;
import app.simplecloud.api.group.GroupQuery;
import app.simplecloud.api.group.GroupServerType;
import app.simplecloud.api.group.ScaleDownConfig;
import app.simplecloud.api.group.ScalingConfig;
import app.simplecloud.api.group.ScalingMode;
import app.simplecloud.api.group.SourceConfig;
import app.simplecloud.api.group.UpdateGroupRequest;
import app.simplecloud.api.internal.cache.NoOpQueryCache;
import app.simplecloud.api.internal.networkcopy.CopiesOffSynchronizer;
import app.simplecloud.api.internal.networkcopy.FakeStateController;
import app.simplecloud.api.internal.networkcopy.NatsNetworkCopySynchronizer;
import app.simplecloud.api.internal.networkcopy.NetworkCopySynchronizer;
import app.simplecloud.api.web.ApiException;
import app.simplecloud.api.web.ApiResponse;
import app.simplecloud.api.web.apis.BlueprintsApi;
import app.simplecloud.api.web.apis.ServerGroupsApi;
import app.simplecloud.api.web.models.ModelsCreateBlueprintRequest;
import app.simplecloud.api.web.models.ModelsCreateBlueprintResponse;
import app.simplecloud.api.web.models.ModelsCreateServerGroupRequest;
import app.simplecloud.api.web.models.ModelsCreateServerGroupResponse;
import app.simplecloud.api.web.models.ModelsListServerGroupsResponse;
import app.simplecloud.api.web.models.ModelsPatchServerGroupRequest;
import app.simplecloud.api.web.models.ModelsScalingMode;
import app.simplecloud.api.web.models.ModelsServerGroupSummary;
import app.simplecloud.api.web.models.ModelsSourceConfig;
import app.simplecloud.api.web.models.ModelsUpdateServerGroupRequest;
import app.simplecloud.api.web.models.ModelsUpdateServerGroupResponse;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.atomic.AtomicInteger;

import static app.simplecloud.api.internal.networkcopy.TestStates.CREATED_AT_MICROS;
import static app.simplecloud.api.internal.networkcopy.TestStates.group;
import static app.simplecloud.api.internal.networkcopy.TestStates.id;
import static app.simplecloud.api.internal.networkcopy.TestStates.snapshot;
import static build.buf.gen.simplecloud.controller.v2.StateCopyMode.STATE_COPY_MODE_ANSWER;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GroupApiImplTest {

    private static final String GROUP_ID = "0b6e2c4a-7d1f-4e3b-9a5c-2f8d6e1b3c7a";

    @Test
    void getGroupById_usesControllerIdFilter() {
        AtomicInteger order = new AtomicInteger();
        FakeServerGroupsApi serverGroupsApi = new FakeServerGroupsApi(order);
        serverGroupsApi.listResponse = listResponseWithGroup("Lobby", null);
        GroupApiImpl api = new GroupApiImpl(options(), new NoOpQueryCache(), serverGroupsApi, new FakeBlueprintsApi(order), new CopiesOffSynchronizer());

        api.getGroupById(GROUP_ID).join();

        assertEquals(GROUP_ID, serverGroupsApi.lastServerGroupId);
        assertEquals(null, serverGroupsApi.lastName);
    }

    @Test
    void getGroupByName_usesControllerNameFilter() {
        AtomicInteger order = new AtomicInteger();
        FakeServerGroupsApi serverGroupsApi = new FakeServerGroupsApi(order);
        serverGroupsApi.listResponse = listResponseWithGroup("Lobby", null);
        GroupApiImpl api = new GroupApiImpl(options(), new NoOpQueryCache(), serverGroupsApi, new FakeBlueprintsApi(order), new CopiesOffSynchronizer());

        api.getGroupByName("Lobby").join();

        assertEquals(null, serverGroupsApi.lastServerGroupId);
        assertEquals("Lobby", serverGroupsApi.lastName);
    }

    @Test
    void createGroup_inlineBlueprint_createsBlueprintFirstAndUsesBlueprintSource() {
        AtomicInteger order = new AtomicInteger();
        FakeBlueprintsApi blueprintsApi = new FakeBlueprintsApi(order);
        FakeServerGroupsApi serverGroupsApi = new FakeServerGroupsApi(order);
        GroupApiImpl api = new GroupApiImpl(options(), new NoOpQueryCache(), serverGroupsApi, blueprintsApi, new CopiesOffSynchronizer());

        RuntimeConfig runtimeConfig = RuntimeConfig.builder()
                .type(RuntimeType.JAVA)
                .with(Map.of("distribution", "temurin"))
                .build();

        CreateBlueprintRequest createBlueprint = CreateBlueprintRequest.builder()
                .configurator("paper")
                .runtimeConfig(runtimeConfig)
                .workflowSteps(List.of("download", "patch"))
                .build();

        CreateGroupRequest request = CreateGroupRequest.builder()
                .name("Lobby")
                .type(GroupServerType.SERVER)
                .createBlueprint(createBlueprint)
                .build();

        Group group = api.createGroup(request).join();

        assertEquals(1, blueprintsApi.postCalls);
        assertEquals(1, serverGroupsApi.postCalls);
        assertTrue(blueprintsApi.postOrder < serverGroupsApi.postOrder);
        assertEquals("Lobby", blueprintsApi.lastCreateRequest.getName());
        assertNotNull(blueprintsApi.lastCreateRequest.getRuntimeConfig());
        assertEquals("java", blueprintsApi.lastCreateRequest.getRuntimeConfig().getType());
        assertEquals("bp-1", serverGroupsApi.lastCreateRequest.getSource().getBlueprint());
        assertEquals(ModelsSourceConfig.TypeEnum.BLUEPRINT, serverGroupsApi.lastCreateRequest.getSource().getType());
        assertNotNull(group.getSource());
        assertEquals("bp-1", group.getSource().getBlueprint());
        assertEquals("Lobby", group.getName());
    }

    @Test
    void createGroup_scalingModeSlots_mapsToGeneratedScalingEnum() {
        AtomicInteger order = new AtomicInteger();
        FakeBlueprintsApi blueprintsApi = new FakeBlueprintsApi(order);
        FakeServerGroupsApi serverGroupsApi = new FakeServerGroupsApi(order);
        GroupApiImpl api = new GroupApiImpl(options(), new NoOpQueryCache(), serverGroupsApi, blueprintsApi, new CopiesOffSynchronizer());

        ScalingConfig scaling = ScalingConfig.builder()
                .minServers(1)
                .maxServers(3)
                .availableSlots(50)
                .playerThreshold(0.8)
                .scalingMode(ScalingMode.SLOTS)
                .build();

        CreateGroupRequest request = CreateGroupRequest.builder()
                .name("Lobby")
                .type(GroupServerType.SERVER)
                .scaling(scaling)
                .build();

        Group group = api.createGroup(request).join();

        assertNotNull(serverGroupsApi.lastCreateRequest.getScaling());
        assertNotNull(serverGroupsApi.lastCreateRequest.getScaling().getScalingMode());
        assertEquals(ModelsScalingMode.ScalingModeSlots, serverGroupsApi.lastCreateRequest.getScaling().getScalingMode());
        assertNotNull(group.getScaling());
        assertEquals(ScalingMode.SLOTS, group.getScaling().getScalingMode());
    }

    @Test
    void createGroup_appliesDashboardDefaults() {
        AtomicInteger order = new AtomicInteger();
        FakeBlueprintsApi blueprintsApi = new FakeBlueprintsApi(order);
        FakeServerGroupsApi serverGroupsApi = new FakeServerGroupsApi(order);
        GroupApiImpl api = new GroupApiImpl(options(), new NoOpQueryCache(), serverGroupsApi, blueprintsApi, new CopiesOffSynchronizer());

        CreateGroupRequest request = CreateGroupRequest.builder()
                .name("Lobby")
                .createBlueprint(CreateBlueprintRequest.builder()
                        .configurator("paper")
                        .serverSoftware("paper")
                        .build())
                .build();

        api.createGroup(request).join();

        assertEquals("Lobby", blueprintsApi.lastCreateRequest.getName());
        assertEquals(List.of("internal/setup"), blueprintsApi.lastCreateRequest.getWorkflowSteps());
        assertEquals("java", blueprintsApi.lastCreateRequest.getRuntimeConfig().getType());
        assertEquals("21", blueprintsApi.lastCreateRequest.getRuntimeConfig().getWith().get("version"));
        assertEquals(List.of("-Dcom.mojang.eula.agree=true"), blueprintsApi.lastCreateRequest.getRuntimeConfig().getWith().get("options"));
        assertEquals(List.of("nogui"), blueprintsApi.lastCreateRequest.getRuntimeConfig().getWith().get("args"));

        assertEquals(ModelsCreateServerGroupRequest.TypeEnum.SERVER, serverGroupsApi.lastCreateRequest.getType());
        assertEquals(Integer.valueOf(50), serverGroupsApi.lastCreateRequest.getMaxPlayers());
        assertEquals(Boolean.TRUE, serverGroupsApi.lastCreateRequest.getActive());
        assertEquals(List.of("Lobby"), serverGroupsApi.lastCreateRequest.getTags());
        assertEquals(Map.of(), serverGroupsApi.lastCreateRequest.getProperties());
        assertEquals("blacklist", serverGroupsApi.lastCreateRequest.getDeployment().getStrategy());
        assertEquals(BigDecimal.valueOf(0.75), serverGroupsApi.lastCreateRequest.getScaling().getPlayerThreshold());
        assertEquals(ModelsScalingMode.ScalingModeSlots, serverGroupsApi.lastCreateRequest.getScaling().getScalingMode());
        assertEquals("3m", serverGroupsApi.lastCreateRequest.getScaling().getScaleDown().getIdleTime());
        assertEquals(Boolean.TRUE, serverGroupsApi.lastCreateRequest.getScaling().getScaleDown().getIgnorePlayers());
        assertEquals(List.of("internal/setup"), serverGroupsApi.lastCreateRequest.getWorkflows().getWhen().getStart());
        assertEquals(List.of("internal/cleanup"), serverGroupsApi.lastCreateRequest.getWorkflows().getWhen().getStop());
        assertEquals(List.of("default/backup", "default/copy-to-template"), serverGroupsApi.lastCreateRequest.getWorkflows().getManual());
    }

    @Test
    void createGroup_inlineBlueprint_resolvesServerUrlFromManifest() {
        AtomicInteger order = new AtomicInteger();
        FakeBlueprintsApi blueprintsApi = new FakeBlueprintsApi(order);
        FakeServerGroupsApi serverGroupsApi = new FakeServerGroupsApi(order);
        GroupApiImpl api = new GroupApiImpl(
                options(),
                new NoOpQueryCache(),
                serverGroupsApi,
                blueprintsApi,
                request -> {
                    if ("paper".equals(request.getServerSoftware()) && "1.21.11".equals(request.getMinecraftVersion())) {
                        return "https://example.com/paper-1.21.11.jar";
                    }
                    return null;
                }, new CopiesOffSynchronizer()
        );

        CreateGroupRequest request = CreateGroupRequest.builder()
                .name("Lobby")
                .createBlueprint(CreateBlueprintRequest.builder()
                        .serverSoftware("paper")
                        .minecraftVersion("1.21.11")
                        .build())
                .build();

        api.createGroup(request).join();

        assertEquals("https://example.com/paper-1.21.11.jar", blueprintsApi.lastCreateRequest.getServerUrl());
    }

    @Test
    void createGroup_partialScaling_appliesDefaultsForUnsetPrimitiveFields() {
        AtomicInteger order = new AtomicInteger();
        FakeBlueprintsApi blueprintsApi = new FakeBlueprintsApi(order);
        FakeServerGroupsApi serverGroupsApi = new FakeServerGroupsApi(order);
        GroupApiImpl api = new GroupApiImpl(options(), new NoOpQueryCache(), serverGroupsApi, blueprintsApi, new CopiesOffSynchronizer());

        ScaleDownConfig scaleDown = ScaleDownConfig.builder()
                .idleTime("5m")
                .build();

        ScalingConfig scaling = ScalingConfig.builder()
                .minServers(1)
                .scaleDown(scaleDown)
                .build();

        CreateGroupRequest request = CreateGroupRequest.builder()
                .name("Lobby")
                .scaling(scaling)
                .build();

        api.createGroup(request).join();

        assertEquals(BigDecimal.valueOf(0.75), serverGroupsApi.lastCreateRequest.getScaling().getPlayerThreshold());
        assertEquals(Boolean.TRUE, serverGroupsApi.lastCreateRequest.getScaling().getScaleDown().getIgnorePlayers());
        assertEquals("5m", serverGroupsApi.lastCreateRequest.getScaling().getScaleDown().getIdleTime());
    }

    @Test
    void createGroup_inlineBlueprint_nonJavaRuntimeDoesNotReceiveJavaDefaults() {
        AtomicInteger order = new AtomicInteger();
        FakeBlueprintsApi blueprintsApi = new FakeBlueprintsApi(order);
        FakeServerGroupsApi serverGroupsApi = new FakeServerGroupsApi(order);
        GroupApiImpl api = new GroupApiImpl(options(), new NoOpQueryCache(), serverGroupsApi, blueprintsApi, new CopiesOffSynchronizer());

        RuntimeConfig runtimeConfig = RuntimeConfig.builder()
                .type(RuntimeType.NODE)
                .with(Map.of("entrypoint", "server.js"))
                .build();

        CreateGroupRequest request = CreateGroupRequest.builder()
                .name("Lobby")
                .createBlueprint(CreateBlueprintRequest.builder()
                        .runtimeConfig(runtimeConfig)
                        .build())
                .build();

        api.createGroup(request).join();

        assertEquals("node", blueprintsApi.lastCreateRequest.getRuntimeConfig().getType());
        assertEquals(Map.of("entrypoint", "server.js"), blueprintsApi.lastCreateRequest.getRuntimeConfig().getWith());
        assertFalse(blueprintsApi.lastCreateRequest.getRuntimeConfig().getWith().containsKey("version"));
        assertFalse(blueprintsApi.lastCreateRequest.getRuntimeConfig().getWith().containsKey("options"));
        assertFalse(blueprintsApi.lastCreateRequest.getRuntimeConfig().getWith().containsKey("args"));
    }

    @Test
    void createGroup_invalidPlayerThresholdFailsBeforeBlueprintCreation() {
        AtomicInteger order = new AtomicInteger();
        FakeBlueprintsApi blueprintsApi = new FakeBlueprintsApi(order);
        FakeServerGroupsApi serverGroupsApi = new FakeServerGroupsApi(order);
        GroupApiImpl api = new GroupApiImpl(options(), new NoOpQueryCache(), serverGroupsApi, blueprintsApi, new CopiesOffSynchronizer());

        ScalingConfig scaling = ScalingConfig.builder()
                .playerThreshold(75)
                .build();

        CreateGroupRequest request = CreateGroupRequest.builder()
                .name("Lobby")
                .scaling(scaling)
                .createBlueprint(CreateBlueprintRequest.builder().configurator("paper").build())
                .build();

        CompletionException failure = assertThrows(CompletionException.class, () -> api.createGroup(request).join());

        assertInstanceOf(IllegalArgumentException.class, failure.getCause());
        assertEquals(0, blueprintsApi.postCalls);
        assertEquals(0, blueprintsApi.deleteCalls);
        assertEquals(0, serverGroupsApi.postCalls);
    }

    @Test
    void createGroup_httpFailure_rollsBackInlineBlueprint() {
        AtomicInteger order = new AtomicInteger();
        FakeBlueprintsApi blueprintsApi = new FakeBlueprintsApi(order);
        FakeServerGroupsApi serverGroupsApi = new FakeServerGroupsApi(order);
        serverGroupsApi.postFailure = new ApiException(400, "bad request");

        GroupApiImpl api = new GroupApiImpl(options(), new NoOpQueryCache(), serverGroupsApi, blueprintsApi, new CopiesOffSynchronizer());
        CreateGroupRequest request = CreateGroupRequest.builder()
                .name("Lobby")
                .createBlueprint(CreateBlueprintRequest.builder().build())
                .build();

        CompletionException failure = assertThrows(CompletionException.class, () -> api.createGroup(request).join());

        assertInstanceOf(RuntimeException.class, failure.getCause());
        assertEquals(List.of("bp-1"), blueprintsApi.deletedBlueprintIds);
        assertEquals(0, serverGroupsApi.getCalls, "HTTP failures should roll back directly without reconciliation");
    }

    @Test
    void createGroup_httpFailure_retriesAndSurfacesRollbackFailure() {
        AtomicInteger order = new AtomicInteger();
        FakeBlueprintsApi blueprintsApi = new FakeBlueprintsApi(order);
        FakeServerGroupsApi serverGroupsApi = new FakeServerGroupsApi(order);
        serverGroupsApi.postFailure = new ApiException(400, "bad request");
        blueprintsApi.deleteFailure = new ApiException(500, "delete failed");

        GroupApiImpl api = new GroupApiImpl(options(), new NoOpQueryCache(), serverGroupsApi, blueprintsApi, new CopiesOffSynchronizer());
        CreateGroupRequest request = CreateGroupRequest.builder()
                .name("Lobby")
                .createBlueprint(CreateBlueprintRequest.builder().configurator("paper").build())
                .build();

        CompletionException failure = assertThrows(CompletionException.class, () -> api.createGroup(request).join());

        assertInstanceOf(RuntimeException.class, failure.getCause());
        assertEquals("Failed to create group and rollback inline blueprint bp-1", failure.getCause().getMessage());
        assertSame(serverGroupsApi.postFailure, failure.getCause().getCause());
        assertArrayEquals(new Throwable[]{blueprintsApi.deleteFailure}, failure.getCause().getSuppressed());
        assertArrayEquals(new Throwable[]{blueprintsApi.deleteFailure}, serverGroupsApi.postFailure.getSuppressed());
        assertEquals(3, blueprintsApi.deleteCalls);
    }

    @Test
    void createGroup_transportFailure_keepsBlueprintWhenGroupAlreadyExists() {
        AtomicInteger order = new AtomicInteger();
        FakeBlueprintsApi blueprintsApi = new FakeBlueprintsApi(order);
        FakeServerGroupsApi serverGroupsApi = new FakeServerGroupsApi(order);
        serverGroupsApi.postFailure = new ApiException("timeout", new IOException("timeout"), 0, null, null);
        serverGroupsApi.listResponse = listResponseWithGroup("Lobby", "bp-1");

        GroupApiImpl api = new GroupApiImpl(options(), new NoOpQueryCache(), serverGroupsApi, blueprintsApi, new CopiesOffSynchronizer());
        CreateGroupRequest request = CreateGroupRequest.builder()
                .name("Lobby")
                .createBlueprint(CreateBlueprintRequest.builder().build())
                .build();

        assertThrows(CompletionException.class, () -> api.createGroup(request).join());

        assertEquals(1, serverGroupsApi.getCalls);
        assertEquals(List.of(), blueprintsApi.deletedBlueprintIds);
    }

    @Test
    void createGroup_http5xx_rollsBackBlueprintWhenReconciliationFindsNoGroup() {
        AtomicInteger order = new AtomicInteger();
        FakeBlueprintsApi blueprintsApi = new FakeBlueprintsApi(order);
        FakeServerGroupsApi serverGroupsApi = new FakeServerGroupsApi(order);
        serverGroupsApi.postFailure = new ApiException(500, "controller unavailable");

        GroupApiImpl api = new GroupApiImpl(options(), new NoOpQueryCache(), serverGroupsApi, blueprintsApi, new CopiesOffSynchronizer());
        CreateGroupRequest request = CreateGroupRequest.builder()
                .name("Lobby")
                .createBlueprint(CreateBlueprintRequest.builder().build())
                .build();

        CompletionException failure = assertThrows(CompletionException.class, () -> api.createGroup(request).join());

        assertInstanceOf(RuntimeException.class, failure.getCause());
        assertEquals(3, serverGroupsApi.getCalls);
        assertEquals(List.of("bp-1"), blueprintsApi.deletedBlueprintIds);
    }

    @Test
    void createGroup_http5xx_keepsBlueprintWhenReconciliationFails() {
        AtomicInteger order = new AtomicInteger();
        FakeBlueprintsApi blueprintsApi = new FakeBlueprintsApi(order);
        FakeServerGroupsApi serverGroupsApi = new FakeServerGroupsApi(order);
        serverGroupsApi.postFailure = new ApiException(500, "controller unavailable");
        serverGroupsApi.listFailure = new ApiException(503, "still unavailable");

        GroupApiImpl api = new GroupApiImpl(options(), new NoOpQueryCache(), serverGroupsApi, blueprintsApi, new CopiesOffSynchronizer());
        CreateGroupRequest request = CreateGroupRequest.builder()
                .name("Lobby")
                .createBlueprint(CreateBlueprintRequest.builder().build())
                .build();

        CompletionException failure = assertThrows(CompletionException.class, () -> api.createGroup(request).join());

        Throwable[] suppressed = serverGroupsApi.postFailure.getSuppressed();
        assertSame(serverGroupsApi.postFailure, failure.getCause().getCause());
        assertEquals(1, suppressed.length);
        assertSame(serverGroupsApi.listFailure, suppressed[0].getCause());
        assertEquals(1, serverGroupsApi.getCalls);
        assertEquals(List.of(), blueprintsApi.deletedBlueprintIds);
    }

    @Test
    void createGroup_inlineBlueprintRejectsConflictingSourceImage() {
        AtomicInteger order = new AtomicInteger();
        FakeBlueprintsApi blueprintsApi = new FakeBlueprintsApi(order);
        FakeServerGroupsApi serverGroupsApi = new FakeServerGroupsApi(order);

        GroupApiImpl api = new GroupApiImpl(options(), new NoOpQueryCache(), serverGroupsApi, blueprintsApi, new CopiesOffSynchronizer());

        SourceConfig source = SourceConfig.builder()
                .image("ghcr.io/example/server:latest")
                .build();

        CreateGroupRequest request = CreateGroupRequest.builder()
                .name("Lobby")
                .source(source)
                .createBlueprint(CreateBlueprintRequest.builder().build())
                .build();

        CompletionException failure = assertThrows(CompletionException.class, () -> api.createGroup(request).join());

        assertInstanceOf(IllegalArgumentException.class, failure.getCause());
        assertEquals(0, blueprintsApi.postCalls);
        assertEquals(0, serverGroupsApi.postCalls);
    }

    @Test
    void deleteGroup_deletesReferencedBlueprintAfterGroup() {
        AtomicInteger order = new AtomicInteger();
        FakeBlueprintsApi blueprintsApi = new FakeBlueprintsApi(order);
        FakeServerGroupsApi serverGroupsApi = new FakeServerGroupsApi(order);
        serverGroupsApi.listResponse = listResponseWithGroup("Lobby", "bp-1");
        GroupApiImpl api = new GroupApiImpl(options(), new NoOpQueryCache(), serverGroupsApi, blueprintsApi, new CopiesOffSynchronizer());

        api.deleteGroup(GROUP_ID).join();

        assertEquals(1, serverGroupsApi.deleteCalls);
        assertEquals(List.of("bp-1"), blueprintsApi.deletedBlueprintIds);
        assertTrue(serverGroupsApi.deleteOrder < blueprintsApi.deleteOrder);
    }

    @Test
    void deleteGroup_withoutReferencedBlueprint_onlyDeletesGroup() {
        AtomicInteger order = new AtomicInteger();
        FakeBlueprintsApi blueprintsApi = new FakeBlueprintsApi(order);
        FakeServerGroupsApi serverGroupsApi = new FakeServerGroupsApi(order);
        serverGroupsApi.listResponse = listResponseWithGroup("Lobby", null);
        GroupApiImpl api = new GroupApiImpl(options(), new NoOpQueryCache(), serverGroupsApi, blueprintsApi, new CopiesOffSynchronizer());

        api.deleteGroup(GROUP_ID).join();

        assertEquals(1, serverGroupsApi.deleteCalls);
        assertEquals(List.of(), blueprintsApi.deletedBlueprintIds);
    }

    @Test
    void updateGroup_partialRequest_usesPatch() {
        AtomicInteger order = new AtomicInteger();
        FakeServerGroupsApi serverGroupsApi = new FakeServerGroupsApi(order);
        GroupApiImpl api = new GroupApiImpl(options(), new NoOpQueryCache(), serverGroupsApi, new FakeBlueprintsApi(order), new CopiesOffSynchronizer());

        Group group = api.updateGroup(
                GROUP_ID,
                UpdateGroupRequest.builder()
                        .active(true)
                        .build()
        ).join();

        assertEquals(1, serverGroupsApi.patchCalls);
        assertEquals(0, serverGroupsApi.putCalls);
        assertEquals(Boolean.TRUE, serverGroupsApi.lastPatchRequest.getActive());
        assertNull(serverGroupsApi.lastPatchRequest.getType());
        assertNull(serverGroupsApi.lastPatchRequest.getName());
        assertEquals(GROUP_ID, group.getServerGroupId());
    }

    @Test
    void readsGroupsFromTheCopyWithTheControllersFiltersOrderAndLimit() {
        AtomicInteger order = new AtomicInteger();
        FakeServerGroupsApi serverGroupsApi = new FakeServerGroupsApi(order);
        FakeStateController controller = new FakeStateController();
        controller.answerLoad(snapshot(STATE_COPY_MODE_ANSWER, 1)
                .addServerGroups(group(id(1), "lobby").addTags("main").setCreatedAtMicros(CREATED_AT_MICROS + 2))
                .addServerGroups(group(id(2), "proxy").setType("PROXY").addTags("main")
                        .setCreatedAtMicros(CREATED_AT_MICROS + 1))
                .addServerGroups(group(id(3), "bedwars").addTags("main").setCreatedAtMicros(CREATED_AT_MICROS))
                .addServerGroups(group(id(4), "event").setCreatedAtMicros(CREATED_AT_MICROS + 3))
                .build());
        NatsNetworkCopySynchronizer synchronizer = controller.startSynchronizer();
        try {
            synchronizer.awaitStartup().join();
            GroupApiImpl api = new GroupApiImpl(
                    options(), new NoOpQueryCache(), serverGroupsApi, new FakeBlueprintsApi(order), synchronizer);

            GroupQuery mainServers = GroupQuery.create().filterByType(GroupServerType.SERVER).filterByTag("main");
            assertEquals(List.of("lobby", "bedwars"), groupNames(api.getAllGroups(mainServers).join()));
            assertEquals(List.of("event", "lobby"), groupNames(api.getAllGroups(GroupQuery.create().limit(2)).join()));
            assertEquals(id(2), api.getGroupByName("proxy").join().getServerGroupId());
            assertEquals("bedwars", api.getGroupById(id(3)).join().getName());
            assertTrue(api.findGroupById(id(9)).join().isEmpty());
            assertEquals(0, serverGroupsApi.getCalls);
        } finally {
            synchronizer.close();
        }
    }

    @Test
    void rejectsInvalidGroupFiltersWhetherTheCopyAnswersOrNot() {
        AtomicInteger order = new AtomicInteger();
        FakeServerGroupsApi serverGroupsApi = new FakeServerGroupsApi(order);
        FakeStateController controller = new FakeStateController();
        controller.answerLoad(snapshot(STATE_COPY_MODE_ANSWER, 1).build());
        NatsNetworkCopySynchronizer answering = controller.startSynchronizer();
        try {
            answering.awaitStartup().join();
            for (NetworkCopySynchronizer synchronizer : List.of(new CopiesOffSynchronizer(), answering)) {
                GroupApiImpl api = new GroupApiImpl(
                        options(), new NoOpQueryCache(), serverGroupsApi, new FakeBlueprintsApi(order), synchronizer);

                assertInvalidRequest(api.getAllGroups(GroupQuery.create().limit(0)));
                assertInvalidRequest(api.getAllGroups(GroupQuery.create().limit(501)));
                assertInvalidRequest(api.getAllGroups(GroupQuery.create().filterByTag("main ")));
                assertInvalidRequest(api.getAllGroups(GroupQuery.create().filterByTag("main,event")));
                assertInvalidRequest(api.getAllGroups(GroupQuery.create().filterByType(GroupServerType.UNKNOWN_SERVER)));
                assertInvalidRequest(api.findGroupByName("\tlobby"));
            }
        } finally {
            answering.close();
        }
        assertEquals(0, serverGroupsApi.getCalls);
    }

    private static void assertInvalidRequest(CompletableFuture<?> read) {
        CompletionException failure = assertThrows(CompletionException.class, read::join);
        CloudApiException cause = assertInstanceOf(CloudApiException.class, failure.getCause());
        assertEquals(CloudApiException.Reason.INVALID_REQUEST, cause.getReason());
    }

    private static List<String> groupNames(List<Group> groups) {
        return groups.stream().map(Group::getName).toList();
    }

    private static CloudApiOptions options() {
        return CloudApiOptions.builder()
                .controllerUrl("http://localhost")
                .networkId("test-network")
                .networkSecret("test-secret")
                .disableCache()
                .build();
    }

    private static ModelsListServerGroupsResponse listResponseWithGroup(String name, String blueprintId) {
        ModelsSourceConfig source = new ModelsSourceConfig();
        source.setType(ModelsSourceConfig.TypeEnum.BLUEPRINT);
        source.setBlueprint(blueprintId);

        ModelsServerGroupSummary summary = new ModelsServerGroupSummary();
        summary.setServerGroupId(GROUP_ID);
        summary.setName(name);
        summary.setType(GroupServerType.SERVER.name());
        summary.setSource(source);
        summary.setCreatedAt("2026-04-22T00:00:00Z");
        summary.setUpdatedAt("2026-04-22T00:00:00Z");

        ModelsListServerGroupsResponse response = new ModelsListServerGroupsResponse();
        response.setServerGroups(List.of(summary));
        return response;
    }

    private static final class FakeBlueprintsApi extends BlueprintsApi {
        private final AtomicInteger order;
        private int postCalls;
        private int postOrder;
        private ModelsCreateBlueprintRequest lastCreateRequest;
        private int deleteCalls;
        private int deleteOrder;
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
            response.setConfigurator(lastCreateRequest.getConfigurator());
            response.setRuntimeConfig(lastCreateRequest.getRuntimeConfig());
            response.setWorkflowSteps(lastCreateRequest.getWorkflowSteps());
            response.setCreatedAt("2026-04-22T00:00:00Z");
            response.setUpdatedAt("2026-04-22T00:00:00Z");
            return response;
        }

        @Override
        public app.simplecloud.api.web.models.ModelsDeleteBlueprintResponse deleteBlueprint(String xNetworkID,
                                                                                                String blueprintId) throws ApiException {
            deleteCalls++;
            deleteOrder = order.incrementAndGet();
            deletedBlueprintIds.add(blueprintId);
            if (deleteFailure != null) {
                throw deleteFailure;
            }
            return new app.simplecloud.api.web.models.ModelsDeleteBlueprintResponse();
        }
    }

    private static final class FakeServerGroupsApi extends ServerGroupsApi {
        private final AtomicInteger order;
        private int postCalls;
        private int patchCalls;
        private int putCalls;
        private int postOrder;
        private int getCalls;
        private int deleteCalls;
        private int deleteOrder;
        private String lastServerGroupId;
        private String lastName;
        private ModelsCreateServerGroupRequest lastCreateRequest;
        private ModelsPatchServerGroupRequest lastPatchRequest;
        private ApiException postFailure;
        private ApiException listFailure;
        private ModelsListServerGroupsResponse listResponse = new ModelsListServerGroupsResponse();

        private FakeServerGroupsApi(AtomicInteger order) {
            this.order = order;
        }

        @Override
        public ApiResponse<app.simplecloud.api.web.models.ModelsDeleteServerGroupResponse> deleteServerGroupWithHttpInfo(
                String xNetworkID,
                String serverGroupId
        ) {
            deleteCalls++;
            deleteOrder = order.incrementAndGet();
            return new ApiResponse<>(200, Map.of(), new app.simplecloud.api.web.models.ModelsDeleteServerGroupResponse());
        }

        @Override
        public ApiResponse<ModelsCreateServerGroupResponse> createServerGroupWithHttpInfo(
                String xNetworkID,
                ModelsCreateServerGroupRequest request
        ) throws ApiException {
            postCalls++;
            postOrder = order.incrementAndGet();
            lastCreateRequest = request;
            if (postFailure != null) {
                throw postFailure;
            }

            ModelsCreateServerGroupResponse response = new ModelsCreateServerGroupResponse();
            response.setServerGroupId(GROUP_ID);
            response.setName(lastCreateRequest.getName());
            response.setType(lastCreateRequest.getType().getValue());
            response.setMinMemory(lastCreateRequest.getMinMemory());
            response.setMaxMemory(lastCreateRequest.getMaxMemory());
            response.setMaxPlayers(lastCreateRequest.getMaxPlayers());
            response.setActive(lastCreateRequest.getActive());
            response.setPriority(lastCreateRequest.getPriority());
            response.setDeployment(lastCreateRequest.getDeployment());
            response.setScaling(lastCreateRequest.getScaling());
            response.setSource(lastCreateRequest.getSource());
            response.setWorkflows(lastCreateRequest.getWorkflows());
            response.setProperties(lastCreateRequest.getProperties());
            response.setTags(lastCreateRequest.getTags());
            response.setCreatedAt("2026-04-22T00:00:00Z");
            response.setUpdatedAt("2026-04-22T00:00:00Z");
            return new ApiResponse<>(201, Map.of(), response);
        }

        @Override
        public ApiResponse<ModelsUpdateServerGroupResponse> patchServerGroupWithHttpInfo(
                String xNetworkID,
                String serverGroupId,
                ModelsPatchServerGroupRequest request
        ) {
            patchCalls++;
            lastPatchRequest = request;
            return new ApiResponse<>(200, Map.of(), updateResponse(serverGroupId, request.getActive()));
        }

        @Override
        public ModelsUpdateServerGroupResponse updateServerGroup(String xNetworkID,
                                                                  String serverGroupId,
                                                                  ModelsUpdateServerGroupRequest request) {
            putCalls++;
            return updateResponse(serverGroupId, request.getActive());
        }

        private ModelsUpdateServerGroupResponse updateResponse(String serverGroupId, Boolean active) {
            ModelsUpdateServerGroupResponse response = new ModelsUpdateServerGroupResponse();
            response.setServerGroupId(serverGroupId);
            response.setName("Lobby");
            response.setType(GroupServerType.SERVER.name());
            response.setActive(active);
            response.setCreatedAt("2026-04-22T00:00:00Z");
            response.setUpdatedAt("2026-04-22T00:00:00Z");
            return response;
        }

        @Override
        public ModelsListServerGroupsResponse listServerGroups(String xNetworkID,
                                                                String serverGroupId,
                                                                String name,
                                                                String type,
                                                                String tags,
                                                                Boolean active,
                                                                String sourceType,
                                                                String blueprintId,
                                                                Integer limit,
                                                                Integer offset) throws ApiException {
            getCalls++;
            lastServerGroupId = serverGroupId;
            lastName = name;
            if (listFailure != null) {
                throw listFailure;
            }
            return listResponse;
        }
    }
}
