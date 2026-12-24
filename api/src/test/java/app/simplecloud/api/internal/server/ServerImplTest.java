package app.simplecloud.api.internal.server;

import app.simplecloud.api.server.Server;
import app.simplecloud.api.server.ServerState;
import app.simplecloud.api.web.models.ModelsPersistentServerInfo;
import app.simplecloud.api.web.models.ModelsServerGroupInfo;
import app.simplecloud.api.web.models.ModelsServerSummary;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ServerImplTest {

    @Test
    void summary_providesAllValues() {
        ModelsServerSummary summary = new ModelsServerSummary();
        summary.setServerId("server-1");
        summary.setNetworkId("network-1");
        summary.setServerGroupId("group-1");
        summary.setPersistentServerId("persistent-1");
        summary.setServerhostId("host-1");
        summary.setNumericalId(4);
        summary.setIp("10.0.0.1");
        summary.setPort(25565);
        summary.setMinMemory(512);
        summary.setMaxMemory(1024);
        summary.setMaxPlayers(50);
        summary.setPlayerCount(12);
        summary.setCpuUsage(new BigDecimal("0.25"));
        summary.setMemoryUsage(new BigDecimal("300.5"));
        summary.setState(ModelsServerSummary.StateEnum.INGAME);
        summary.setCreatedAt("2026-04-22T00:00:00Z");
        summary.setUpdatedAt("2026-04-23T00:00:00Z");
        summary.setLastActivity("2026-04-24T00:00:00Z");
        summary.putPropertiesItem("key", "value");

        Server server = new ServerImpl(summary);

        assertEquals("server-1", server.getServerId());
        assertEquals("network-1", server.getNetworkId());
        assertEquals("group-1", server.getServerGroupId());
        assertEquals("persistent-1", server.getPersistentServerId());
        assertEquals("host-1", server.getServerhostId());
        assertEquals(4, server.getNumericalId());
        assertEquals("10.0.0.1", server.getIp());
        assertEquals(25565, server.getPort());
        assertEquals(512, server.getMinMemory());
        assertEquals(1024, server.getMaxMemory());
        assertEquals(50, server.getMaxPlayers());
        assertEquals(12, server.getPlayerCount());
        assertEquals(0.25, server.getCpuUsage());
        assertEquals(300.5, server.getMemoryUsage());
        assertEquals(ServerState.INGAME, server.getState());
        assertEquals("2026-04-22T00:00:00Z", server.getCreatedAt());
        assertEquals("2026-04-23T00:00:00Z", server.getUpdatedAt());
        assertEquals("2026-04-24T00:00:00Z", server.getLastActivity());
        assertEquals(Map.of("key", "value"), server.getProperties());
        assertThrows(UnsupportedOperationException.class, server.getProperties()::clear);
    }

    @Test
    void getState_convertsEveryHttpState() {
        for (ModelsServerSummary.StateEnum state : ModelsServerSummary.StateEnum.values()) {
            ModelsServerSummary summary = new ModelsServerSummary();
            summary.setState(state);

            assertEquals(state.getValue(), new ServerImpl(summary).getState().name());
        }
    }

    @Test
    void missingValues_failOnlyWhenRequiredValueIsRead() {
        Server server = new ServerImpl(new ModelsServerSummary());

        assertMissing("Server ID is null", server::getServerId);
        assertMissing("Numerical ID is null", server::getNumericalId);
        assertMissing("Serverhost ID is null", server::getServerhostId);
        assertMissing("Network ID is null", server::getNetworkId);
        assertMissing("Min memory is null", server::getMinMemory);
        assertMissing("Max memory is null", server::getMaxMemory);
        assertMissing("Max players is null", server::getMaxPlayers);
        assertMissing("Server state is null", server::getState);
        assertMissing("Created at timestamp is null", server::getCreatedAt);
        assertMissing("Updated at timestamp is null", server::getUpdatedAt);
        assertMissing(
                "Server has no base configuration (neither group nor persistent server)",
                server::getServerBase
        );
        assertNull(server.getServerGroupId());
        assertNull(server.getPersistentServerId());
        assertNull(server.getIp());
        assertNull(server.getPort());
        assertNull(server.getCpuUsage());
        assertNull(server.getMemoryUsage());
        assertNull(server.getPlayerCount());
        assertNull(server.getLastActivity());
        assertNull(server.getBlueprint());
        assertNull(server.getGroup());
        assertNull(server.getPersistentServer());
        assertTrue(server.getProperties().isEmpty());
    }

    @Test
    void embeddedGroup_isTheServerBase() {
        ModelsServerSummary summary = new ModelsServerSummary();
        summary.setServerGroup(new ModelsServerGroupInfo().id("group-1"));

        Server server = new ServerImpl(summary);

        assertEquals("group-1", server.getGroup().getServerGroupId());
        assertSame(server.getGroup(), server.getGroup());
        assertSame(server.getGroup(), server.getServerBase());
        assertNull(server.getPersistentServer());
    }

    @Test
    void embeddedPersistentServer_isTheServerBase() {
        ModelsServerSummary summary = new ModelsServerSummary();
        summary.setPersistentServer(new ModelsPersistentServerInfo().id("persistent-1"));

        Server server = new ServerImpl(summary);

        assertEquals("persistent-1", server.getPersistentServer().getPersistentServerId());
        assertSame(server.getPersistentServer(), server.getPersistentServer());
        assertSame(server.getPersistentServer(), server.getServerBase());
        assertNull(server.getGroup());
    }

    @Test
    void embeddedGroupAndPersistentServer_makeTheGroupTheServerBase() {
        ModelsServerSummary summary = new ModelsServerSummary();
        summary.setServerGroup(new ModelsServerGroupInfo().id("group-1"));
        summary.setPersistentServer(new ModelsPersistentServerInfo().id("persistent-1"));

        Server server = new ServerImpl(summary);

        assertSame(server.getGroup(), server.getServerBase());
    }

    @Test
    void embeddedGroupWithInvalidConfig_leavesServerReadable() {
        ModelsServerSummary summary = new ModelsServerSummary();
        summary.setServerId("server-1");
        summary.setServerGroup(new ModelsServerGroupInfo()
                .name("Lobby")
                .scalingConfig(Map.of("scaling_mode", "")));

        Server server = new ServerImpl(summary);

        assertEquals("server-1", server.getServerId());
        assertEquals("Lobby", server.getGroup().getName());
        assertThrows(IllegalArgumentException.class, () -> server.getGroup().getScaling());
    }

    private static void assertMissing(String message, Runnable getter) {
        assertEquals(message, assertThrows(IllegalStateException.class, getter::run).getMessage());
    }
}
