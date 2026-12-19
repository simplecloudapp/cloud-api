package app.simplecloud.api.internal.event.server;

import app.simplecloud.api.server.ServerState;
import build.buf.gen.simplecloud.controller.v2.BaseServerConfig;
import build.buf.gen.simplecloud.controller.v2.PersistentServerConfig;
import build.buf.gen.simplecloud.controller.v2.ScalingConfig;
import build.buf.gen.simplecloud.controller.v2.ServerGroupConfig;
import build.buf.gen.simplecloud.controller.v2.ServerRuntimeInfo;
import build.buf.gen.simplecloud.controller.v2.ServerStartedEvent;
import build.buf.gen.simplecloud.controller.v2.ServerUpdatedEvent;
import build.buf.gen.simplecloud.controller.v2.WorkflowConfig;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static build.buf.gen.simplecloud.controller.v2.ServerState.SERVER_STATE_AVAILABLE;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

class ServerEventModelMapperTest {
    @Test
    void incompleteGroupSettingsDoNotPreventReadingTheServer() {
        var base = BaseServerConfig.newBuilder().setName("lobby").setMaxPlayers(20).build();
        var event = ServerStartedEvent.newBuilder()
                .setServerGroupId("group")
                .setPersistentServerId(" ")
                .setTimestamp(1)
                .setState(SERVER_STATE_AVAILABLE)
                .setGroupConfig(ServerGroupConfig.newBuilder()
                        .setBaseConfig(base)
                        .setScaling(ScalingConfig.getDefaultInstance()))
                .build();

        var server = new ServerStartedEventImpl(event).getServer();

        assertEquals(ServerState.AVAILABLE, server.getState());
        assertEquals("1970-01-01T00:00:01Z", server.getCreatedAt());
        assertNull(server.getPersistentServerId());
        assertEquals(0, server.getPlayerCount());
        assertEquals(Map.of(), server.getProperties());
        assertThrows(IllegalStateException.class, server::getNumericalId);
        assertThrows(IllegalStateException.class, server::getMaxPlayers);
        var group = server.getGroup();
        assertEquals("lobby", group.getName());
        assertEquals(server.getCreatedAt(), group.getUpdatedAt());
        assertNull(group.getMaxPlayers());
        assertEquals(List.of(), group.getWorkflows().getManual());
        assertThrows(IllegalArgumentException.class, group::getScaling);
    }

    @Test
    void eventServerAndItsParentHaveReadOnlyProperties() {
        var base = BaseServerConfig.newBuilder().putProperties("map", "Desert").addTags("hub").build();
        var event = ServerUpdatedEvent.newBuilder()
                .setPersistentServerId("persistent")
                .setConfig(base)
                .setPersistentServerConfig(PersistentServerConfig.newBuilder().setBaseConfig(base))
                .build();

        var server = new ServerUpdatedEventImpl(event).getServer();

        assertThrows(UnsupportedOperationException.class, server.getProperties()::clear);
        assertThrows(UnsupportedOperationException.class, server.getPersistentServer().getProperties()::clear);
        assertThrows(UnsupportedOperationException.class, server.getPersistentServer().getTags()::clear);
    }

    @Test
    void editingWorkflowListsLeavesBothKindsOfEventParentUnchanged() {
        var base = BaseServerConfig.newBuilder()
                .setWorkflows(WorkflowConfig.newBuilder().addManual("backup"))
                .build();
        var groupEvent = ServerUpdatedEvent.newBuilder()
                .setServerGroupId("group")
                .setGroupConfig(ServerGroupConfig.newBuilder().setBaseConfig(base))
                .build();
        var persistentEvent = ServerUpdatedEvent.newBuilder()
                .setPersistentServerId("persistent")
                .setPersistentServerConfig(PersistentServerConfig.newBuilder().setBaseConfig(base))
                .build();
        var group = new ServerUpdatedEventImpl(groupEvent).getServer().getGroup();
        var persistent = new ServerUpdatedEventImpl(persistentEvent).getServer().getPersistentServer();

        group.getWorkflows().getManual().clear();
        persistent.getWorkflows().getManual().clear();

        assertEquals(List.of("backup"), group.getWorkflows().getManual());
        assertEquals(List.of("backup"), persistent.getWorkflows().getManual());
    }

    @Test
    void onlyTheRunningServerReportsTheRuntimePlayerCount() {
        var base = BaseServerConfig.newBuilder()
                .setMaxPlayers(20)
                .putProperties("enabled", "true")
                .build();
        var event = ServerUpdatedEvent.newBuilder()
                .setPersistentServerId("persistent")
                .setConfig(base)
                .setPersistentServerConfig(PersistentServerConfig.newBuilder().setBaseConfig(base))
                .setRuntimeInfo(ServerRuntimeInfo.newBuilder()
                        .setServerhostId("host")
                        .setPlayerCount(4)
                        .setMaxPlayers(16)
                        .setState(SERVER_STATE_AVAILABLE))
                .build();

        var server = new ServerUpdatedEventImpl(event).getServer();

        assertEquals(ServerState.AVAILABLE, server.getState());
        assertEquals(4, server.getPlayerCount());
        assertEquals(16, server.getMaxPlayers());
        assertEquals(Map.of("enabled", true), server.getProperties());
        var persistent = server.getPersistentServer();
        assertEquals("host", persistent.getServerhostId());
        assertEquals(16, persistent.getMaxPlayers());
        assertEquals(0, persistent.getPlayerCount());
        assertNull(persistent.getWorkflows());
    }
}
