package app.simplecloud.api.internal.event.server;

import app.simplecloud.api.group.DeploymentStrategy;
import app.simplecloud.api.group.Group;
import app.simplecloud.api.group.GroupServerType;
import app.simplecloud.api.group.ScalingMode;
import app.simplecloud.api.group.SourceType;
import app.simplecloud.api.persistentserver.PersistentServer;
import app.simplecloud.api.server.Server;
import app.simplecloud.api.server.ServerState;
import build.buf.gen.simplecloud.controller.v2.BaseServerConfig;
import build.buf.gen.simplecloud.controller.v2.BlueprintConfig;
import build.buf.gen.simplecloud.controller.v2.DeploymentConfig;
import build.buf.gen.simplecloud.controller.v2.DeploymentHost;
import build.buf.gen.simplecloud.controller.v2.ImageConfig;
import build.buf.gen.simplecloud.controller.v2.PersistentServerConfig;
import build.buf.gen.simplecloud.controller.v2.ScaleDownConfig;
import build.buf.gen.simplecloud.controller.v2.ScalingConfig;
import build.buf.gen.simplecloud.controller.v2.ServerGroupConfig;
import build.buf.gen.simplecloud.controller.v2.ServerRuntimeInfo;
import build.buf.gen.simplecloud.controller.v2.ServerType;
import build.buf.gen.simplecloud.controller.v2.SourceConfig;
import build.buf.gen.simplecloud.controller.v2.WorkflowConfig;
import build.buf.gen.simplecloud.controller.v2.WorkflowTriggers;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ServerEventModelMapperTest {
    private static final long TIMESTAMP = 1_776_816_000L;
    private static final String EVENT_TIME = "2026-04-22T00:00:00Z";

    private static final ServerRuntimeInfo RUNTIME = ServerRuntimeInfo.newBuilder()
            .setIp("10.0.0.1")
            .setPort(25565)
            .setNumericalId(4)
            .setServerhostId("host-1")
            .setState(build.buf.gen.simplecloud.controller.v2.ServerState.SERVER_STATE_AVAILABLE)
            .setPlayerCount(12)
            .setMaxPlayers(80)
            .build();

    private static final BaseServerConfig BASE = BaseServerConfig.newBuilder()
            .setName("Lobby")
            .setType(ServerType.SERVER_TYPE_SERVER)
            .setMinMemory(512)
            .setMaxMemory(1024)
            .setMaxPlayers(50)
            .setActive(true)
            .setPriority(3)
            .addTags("tag-1")
            .putProperties("number", "5")
            .putProperties("text", "\"quoted\"")
            .putProperties("list", "[true]")
            .putProperties("invalid", "{broken")
            .putProperties("empty", "")
            .setSourceConfig(SourceConfig.newBuilder()
                    .setSourceType(build.buf.gen.simplecloud.controller.v2.SourceType.SOURCE_TYPE_BLUEPRINT)
                    .setBlueprint(BlueprintConfig.newBuilder().setBlueprintId("blueprint-1").setName("Paper")))
            .setWorkflows(WorkflowConfig.newBuilder()
                    .addManual("backup")
                    .setWhen(WorkflowTriggers.newBuilder().addStart("prepare").addStop("save")))
            .build();

    @Test
    void mapServer_readsServerValues() {
        Server server = mapGroupServer(BASE, RUNTIME, ServerGroupConfig.newBuilder().setBaseConfig(BASE).build());

        assertEquals("network-1", server.getNetworkId());
        assertEquals("server-1", server.getServerId());
        assertEquals("group-1", server.getServerGroupId());
        assertNull(server.getPersistentServerId());
        assertEquals("host-1", server.getServerhostId());
        assertEquals(4, server.getNumericalId());
        assertEquals("10.0.0.1", server.getIp());
        assertEquals(25565, server.getPort());
        assertEquals(512, server.getMinMemory());
        assertEquals(1024, server.getMaxMemory());
        assertEquals(80, server.getMaxPlayers());
        assertEquals(12, server.getPlayerCount());
        assertEquals(ServerState.AVAILABLE, server.getState());
        assertEquals(EVENT_TIME, server.getCreatedAt());
        assertEquals(EVENT_TIME, server.getUpdatedAt());
        assertNull(server.getCpuUsage());
        assertNull(server.getMemoryUsage());
        assertNull(server.getLastActivity());
        assertNull(server.getBlueprint());
        assertNull(server.getPersistentServer());
        assertSame(server.getGroup(), server.getServerBase());
    }

    @Test
    void mapServer_decodesJsonPropertiesIntoMutableMaps() {
        Server server = mapGroupServer(BASE, RUNTIME, ServerGroupConfig.newBuilder().setBaseConfig(BASE).build());

        assertDecodedProperties(server.getProperties());
        assertDecodedProperties(server.getGroup().getProperties());
        server.getProperties().put("added", 1);
        assertEquals(1, server.getProperties().get("added"));
        assertFalse(server.getGroup().getProperties().containsKey("added"));
    }

    @Test
    void mapServer_prefersExplicitStateOverRuntimeState() {
        Server server = ServerEventModelMapper.mapServer(
                "network-1", "server-1", "", "", BASE, RUNTIME,
                build.buf.gen.simplecloud.controller.v2.ServerState.SERVER_STATE_STOPPING,
                null, null, TIMESTAMP);

        assertEquals(ServerState.STOPPING, server.getState());
    }

    @Test
    void mapServer_convertsEveryKnownState() {
        for (var state : build.buf.gen.simplecloud.controller.v2.ServerState.values()) {
            Server server = ServerEventModelMapper.mapServer(
                    "network-1", "server-1", "", "", BASE, RUNTIME, state, null, null, TIMESTAMP);

            if (state.name().equals("UNRECOGNIZED") || state.name().endsWith("_UNSPECIFIED")) {
                assertMissing("Server state is null", server::getState);
            } else {
                assertEquals(state.name(), "SERVER_STATE_" + server.getState().name());
            }
        }
    }

    @Test
    void mapServerWithoutRuntime_usesConfiguredMaxPlayers() {
        Server server = mapGroupServer(BASE, null, null);

        assertEquals(50, server.getMaxPlayers());
        assertEquals(0, server.getPlayerCount());
        assertNull(server.getIp());
        assertNull(server.getPort());
        assertMissing("Numerical ID is null", server::getNumericalId);
        assertMissing("Serverhost ID is null", server::getServerhostId);
        assertMissing("Server state is null", server::getState);
        assertNull(server.getGroup());
        assertMissing(
                "Server has no base configuration (neither group nor persistent server)",
                server::getServerBase
        );
    }

    @Test
    void mapServerWithoutConfig_leavesConfiguredValuesMissing() {
        Server server = mapGroupServer(null, RUNTIME, null);

        assertMissing("Min memory is null", server::getMinMemory);
        assertMissing("Max memory is null", server::getMaxMemory);
        assertMissing("Max players is null", server::getMaxPlayers);
        assertEquals(12, server.getPlayerCount());
        server.getProperties().put("added", 1);
        assertEquals(Map.of("added", 1), server.getProperties());
    }

    @Test
    void mapServerWithEmptyRuntime_keepsProtoDefaults() {
        Server server = mapGroupServer(BASE, ServerRuntimeInfo.getDefaultInstance(), null);

        assertEquals("", server.getIp());
        assertEquals(0, server.getPort());
        assertEquals(0, server.getNumericalId());
        assertEquals(0, server.getMaxPlayers());
        assertMissing("Serverhost ID is null", server::getServerhostId);
        assertMissing("Server state is null", server::getState);
    }

    @Test
    void mapServerWithNegativeRuntimeMaxPlayers_usesConfiguredMaxPlayers() {
        ServerRuntimeInfo runtime = RUNTIME.toBuilder().setMaxPlayers(-1).build();

        assertEquals(50, mapGroupServer(BASE, runtime, null).getMaxPlayers());
        assertEquals(50, mapPersistentServer(BASE, runtime, "").getMaxPlayers());
    }

    @Test
    void mapServer_treatsBlankIdsAsMissing() {
        Server server = ServerEventModelMapper.mapServer(
                "network-1", "server-1", " ", "", BASE, RUNTIME, null, null, null, TIMESTAMP);

        assertNull(server.getServerGroupId());
        assertNull(server.getPersistentServerId());
    }

    @Test
    void mapServerWithPersistentConfig_keepsEmptyPersistentServerId() {
        PersistentServerConfig config = PersistentServerConfig.newBuilder().setBaseConfig(BASE).build();

        Server server = ServerEventModelMapper.mapServer(
                "network-1", "server-1", "", "", BASE, RUNTIME, null, null, config, TIMESTAMP);

        assertEquals("", server.getPersistentServerId());
        assertEquals("", server.getPersistentServer().getPersistentServerId());
    }

    @Test
    void mapServer_ignoresConfigsWithoutBaseConfig() {
        Server server = ServerEventModelMapper.mapServer(
                "network-1", "server-1", "group-1", "persistent-1", BASE, RUNTIME, null,
                ServerGroupConfig.getDefaultInstance(), PersistentServerConfig.getDefaultInstance(), TIMESTAMP);

        assertNull(server.getGroup());
        assertNull(server.getPersistentServer());
        assertEquals("persistent-1", server.getPersistentServerId());
    }

    @Test
    void eventGroup_readsConfigsAndLeavesLimitsNull() {
        Group group = mapGroup(ServerGroupConfig.newBuilder()
                .setBaseConfig(BASE)
                .setDeployment(DeploymentConfig.newBuilder()
                        .setStrategy(build.buf.gen.simplecloud.controller.v2.DeploymentStrategy.DEPLOYMENT_STRATEGY_BLACKLIST)
                        .addHosts(DeploymentHost.newBuilder().setName("host-1").setPriority(7)))
                .setScaling(ScalingConfig.newBuilder()
                        .setMinServers(1)
                        .setMaxServers(4)
                        .setAvailableSlots(20)
                        .setPlayerThreshold(0.1)
                        .setScalingMode(build.buf.gen.simplecloud.controller.v2.ScalingMode.SCALING_MODE_SERVER)
                        .setScaleDown(ScaleDownConfig.newBuilder().setIdleTime("5m").setIgnorePlayers(true)))
                .build());

        assertEquals("group-1", group.getServerGroupId());
        assertEquals("Lobby", group.getName());
        assertEquals(GroupServerType.SERVER, group.getType());
        assertEquals(EVENT_TIME, group.getCreatedAt());
        assertEquals(EVENT_TIME, group.getUpdatedAt());
        assertNull(group.getMinMemory());
        assertNull(group.getMaxMemory());
        assertNull(group.getMaxPlayers());
        assertNull(group.isActive());
        assertNull(group.getPriority());

        assertEquals(DeploymentStrategy.BLACKLIST, group.getDeployment().getStrategy());
        assertEquals("host-1", group.getDeployment().getHosts()[0].getName());
        assertEquals(7, group.getDeployment().getHosts()[0].getPriority());

        assertEquals(1, group.getScaling().getMinServers());
        assertEquals(4, group.getScaling().getMaxServers());
        assertEquals(20, group.getScaling().getAvailableSlots());
        assertEquals(0.1, group.getScaling().getPlayerThreshold());
        assertEquals(ScalingMode.PLAYERS, group.getScaling().getScalingMode());
        assertEquals("5m", group.getScaling().getScaleDown().getIdleTime());
        assertTrue(group.getScaling().getScaleDown().isIgnorePlayers());

        assertEquals(SourceType.BLUEPRINT, group.getSource().getType());
        assertEquals("blueprint-1", group.getSource().getBlueprint());
        assertNull(group.getSource().getImage());

        assertEquals(List.of("backup"), group.getWorkflows().getManual());
        assertEquals(List.of("prepare"), group.getWorkflows().getWhen().getStart());
        assertEquals(List.of("save"), group.getWorkflows().getWhen().getStop());
    }

    @Test
    void eventGroup_returnsSameMutableObjects() {
        Group group = mapGroup(ServerGroupConfig.newBuilder()
                .setBaseConfig(BASE)
                .setScaling(ScalingConfig.newBuilder()
                        .setScalingMode(build.buf.gen.simplecloud.controller.v2.ScalingMode.SCALING_MODE_SLOTS))
                .build());

        group.getScaling().setMaxServers(9);
        group.getWorkflows().getManual().add("restart");
        group.getWorkflows().getWhen().getStart().add("warm-up");
        group.getTags().add("tag-2");

        assertEquals(9, group.getScaling().getMaxServers());
        assertEquals(List.of("backup", "restart"), group.getWorkflows().getManual());
        assertEquals(List.of("prepare", "warm-up"), group.getWorkflows().getWhen().getStart());
        assertEquals(List.of("tag-1", "tag-2"), group.getTags());
    }

    @Test
    void eventGroupWithMinimalConfig_hasEmptyWorkflowsAndNoOtherConfigs() {
        Group group = mapGroup(ServerGroupConfig.newBuilder()
                .setBaseConfig(BaseServerConfig.getDefaultInstance())
                .build());

        assertEquals("", group.getName());
        assertThrows(IllegalStateException.class, group::getType);
        assertNull(group.getDeployment());
        assertNull(group.getScaling());
        assertNull(group.getSource());
        assertEquals(List.of(), group.getWorkflows().getManual());
        assertNull(group.getWorkflows().getWhen());
        assertEquals(Map.of(), group.getProperties());
        assertEquals(List.of(), group.getTags());
    }

    @Test
    void eventGroupWithEmptyDeploymentAndScaling_keepsProtoDefaults() {
        Group group = mapGroup(ServerGroupConfig.newBuilder()
                .setBaseConfig(BASE)
                .setDeployment(DeploymentConfig.getDefaultInstance())
                .setScaling(ScalingConfig.newBuilder()
                        .setScalingMode(build.buf.gen.simplecloud.controller.v2.ScalingMode.SCALING_MODE_SLOTS))
                .build());

        assertNull(group.getDeployment().getStrategy());
        assertEquals(0, group.getDeployment().getHosts().length);
        assertEquals(ScalingMode.SLOTS, group.getScaling().getScalingMode());
        assertTrue(group.getScaling().hasPlayerThreshold());
        assertNull(group.getScaling().getScaleDown());
    }

    @Test
    void eventGroupWithUnspecifiedEnums_failsOnEachReadOfThatConfig() {
        BaseServerConfig base = BASE.toBuilder()
                .setSourceConfig(SourceConfig.newBuilder().setImage(ImageConfig.newBuilder().setImage("image-1")))
                .build();
        Group group = mapGroup(ServerGroupConfig.newBuilder()
                .setBaseConfig(base)
                .setScaling(ScalingConfig.newBuilder().setMinServers(1))
                .build());

        assertEquals("Lobby", group.getName());
        for (int read = 0; read < 2; read++) {
            assertInvalid("Unexpected value 'UNSPECIFIED'", group::getScaling);
            assertInvalid("Unexpected value 'unspecified'", group::getSource);
        }
    }

    @Test
    void eventGroupWithUnrecognizedEnums_failsOnlyForScalingAndSource() {
        BaseServerConfig base = BASE.toBuilder()
                .setTypeValue(99)
                .setSourceConfig(SourceConfig.newBuilder().setSourceTypeValue(99))
                .build();
        Group group = mapGroup(ServerGroupConfig.newBuilder()
                .setBaseConfig(base)
                .setDeployment(DeploymentConfig.newBuilder().setStrategyValue(99))
                .setScaling(ScalingConfig.newBuilder().setScalingModeValue(99))
                .build());

        assertMissing("Group type is null", group::getType);
        assertNull(group.getDeployment().getStrategy());
        assertInvalid("Unexpected value 'UNRECOGNIZED'", group::getScaling);
        assertInvalid("Unexpected value 'unrecognized'", group::getSource);
    }

    @Test
    void eventPersistentServer_readsConfigAndRuntime() {
        Server server = ServerEventModelMapper.mapServer(
                "network-1", "server-1", "", "persistent-1", BASE, RUNTIME, null, null,
                PersistentServerConfig.newBuilder().setBaseConfig(BASE).setDeploymentHost("host-2").build(),
                TIMESTAMP);
        PersistentServer persistentServer = server.getPersistentServer();

        assertEquals("persistent-1", server.getPersistentServerId());
        assertNull(server.getGroup());
        assertSame(persistentServer, server.getServerBase());
        assertEquals("persistent-1", persistentServer.getPersistentServerId());
        assertEquals("Lobby", persistentServer.getName());
        assertEquals(GroupServerType.SERVER, persistentServer.getType());
        assertEquals(512, persistentServer.getMinMemory());
        assertEquals(1024, persistentServer.getMaxMemory());
        assertEquals(80, persistentServer.getMaxPlayers());
        assertEquals(0, persistentServer.getPlayerCount());
        assertEquals(true, persistentServer.isActive());
        assertNull(persistentServer.getPriority());
        assertEquals("host-2", persistentServer.getServerhostId());
        assertEquals(EVENT_TIME, persistentServer.getCreatedAt());
        assertEquals(EVENT_TIME, persistentServer.getUpdatedAt());
        assertEquals("blueprint-1", persistentServer.getSource().getBlueprint());
        assertEquals(List.of("backup"), persistentServer.getWorkflows().getManual());
        assertEquals(List.of("save"), persistentServer.getWorkflows().getWhen().getStop());
        assertDecodedProperties(persistentServer.getProperties());
        persistentServer.getTags().add("tag-2");
        assertEquals(List.of("tag-1", "tag-2"), persistentServer.getTags());
    }

    @Test
    void eventPersistentServerWithoutDeploymentHost_usesRuntimeHost() {
        assertEquals("host-1", mapPersistentServer(BASE, RUNTIME, "").getServerhostId());
        assertNull(mapPersistentServer(BASE, null, "").getServerhostId());
        assertNull(mapPersistentServer(BASE, ServerRuntimeInfo.getDefaultInstance(), "").getServerhostId());
    }

    @Test
    void eventPersistentServerWithMinimalConfig_hasNoWorkflowsOrSource() {
        PersistentServer persistentServer = mapPersistentServer(BaseServerConfig.getDefaultInstance(), null, "");

        assertNull(persistentServer.getWorkflows());
        assertNull(persistentServer.getSource());
        assertEquals(0, persistentServer.getMaxPlayers());
        assertEquals(Map.of(), persistentServer.getProperties());
    }

    @Test
    void eventPersistentServerWithUnspecifiedSource_failsWhileMapping() {
        BaseServerConfig base = BASE.toBuilder()
                .setSourceConfig(SourceConfig.newBuilder().setImage(ImageConfig.newBuilder().setImage("image-1")))
                .build();

        assertInvalid("Unexpected value 'unspecified'", () -> mapPersistentServer(base, RUNTIME, ""));
    }

    private static Server mapGroupServer(
            BaseServerConfig config,
            ServerRuntimeInfo runtime,
            ServerGroupConfig groupConfig
    ) {
        return ServerEventModelMapper.mapServer(
                "network-1", "server-1", "group-1", "", config, runtime, null, groupConfig, null, TIMESTAMP);
    }

    private static Group mapGroup(ServerGroupConfig groupConfig) {
        return mapGroupServer(BASE, RUNTIME, groupConfig).getGroup();
    }

    private static PersistentServer mapPersistentServer(
            BaseServerConfig base,
            ServerRuntimeInfo runtime,
            String deploymentHost
    ) {
        PersistentServerConfig config = PersistentServerConfig.newBuilder()
                .setBaseConfig(base)
                .setDeploymentHost(deploymentHost)
                .build();
        return ServerEventModelMapper.mapServer(
                "network-1", "server-1", "", "persistent-1", base, runtime, null, null, config, TIMESTAMP
        ).getPersistentServer();
    }

    private static void assertDecodedProperties(Map<String, Object> properties) {
        assertEquals(5.0, properties.get("number"));
        assertEquals("quoted", properties.get("text"));
        assertEquals(List.of(true), properties.get("list"));
        assertEquals("{broken", properties.get("invalid"));
        assertTrue(properties.containsKey("empty"));
        assertNull(properties.get("empty"));
    }

    private static void assertMissing(String message, Runnable getter) {
        assertEquals(message, assertThrows(IllegalStateException.class, getter::run).getMessage());
    }

    private static void assertInvalid(String message, Runnable read) {
        assertEquals(message, assertThrows(IllegalArgumentException.class, read::run).getMessage());
    }
}
