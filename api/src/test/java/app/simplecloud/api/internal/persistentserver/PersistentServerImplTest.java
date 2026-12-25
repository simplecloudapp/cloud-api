package app.simplecloud.api.internal.persistentserver;

import app.simplecloud.api.group.GroupServerType;
import app.simplecloud.api.group.SourceType;
import app.simplecloud.api.persistentserver.PersistentServer;
import app.simplecloud.api.web.models.ModelsPersistentServerInfo;
import app.simplecloud.api.web.models.ModelsPersistentServerSummary;
import app.simplecloud.api.web.models.ModelsSourceConfig;
import app.simplecloud.api.web.models.ModelsWorkflowWhen;
import app.simplecloud.api.web.models.ModelsWorkflowsConfig;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

class PersistentServerImplTest {

    @Test
    void summary_providesAllValues() {
        ModelsPersistentServerSummary summary = new ModelsPersistentServerSummary();
        summary.setPersistentServerId("persistent-1");
        summary.setName("Survival");
        summary.setType("SERVER");
        summary.setMinMemory(512);
        summary.setMaxMemory(1024);
        summary.setMaxPlayers(50);
        summary.setPlayerCount(12);
        summary.setActive(true);
        summary.setPriority(3);
        summary.setServerhostId("host-1");
        summary.setCreatedAt("2026-04-22T00:00:00Z");
        summary.setUpdatedAt("2026-04-23T00:00:00Z");
        summary.setSource(new ModelsSourceConfig().type(ModelsSourceConfig.TypeEnum.IMAGE).image("image-1"));
        summary.setWorkflows(new ModelsWorkflowsConfig()
                .addManualItem("backup")
                .when(new ModelsWorkflowWhen().addStartItem("prepare").addStopItem("save")));

        PersistentServer server = new PersistentServerImpl(summary);

        assertEquals("persistent-1", server.getPersistentServerId());
        assertEquals("Survival", server.getName());
        assertEquals(GroupServerType.SERVER, server.getType());
        assertEquals(512, server.getMinMemory());
        assertEquals(1024, server.getMaxMemory());
        assertEquals(50, server.getMaxPlayers());
        assertEquals(12, server.getPlayerCount());
        assertEquals(true, server.isActive());
        assertEquals(3, server.getPriority());
        assertEquals("host-1", server.getServerhostId());
        assertEquals("2026-04-22T00:00:00Z", server.getCreatedAt());
        assertEquals("2026-04-23T00:00:00Z", server.getUpdatedAt());
        assertEquals(SourceType.IMAGE, server.getSource().getType());
        assertEquals("image-1", server.getSource().getImage());
        assertEquals(List.of("backup"), server.getWorkflows().getManual());
        assertEquals(List.of("prepare"), server.getWorkflows().getWhen().getStart());
        assertEquals(List.of("save"), server.getWorkflows().getWhen().getStop());
    }

    @Test
    void summary_givesEachCallerItsOwnConfigs() {
        ModelsPersistentServerSummary summary = new ModelsPersistentServerSummary();
        summary.setSource(new ModelsSourceConfig().image("image-1"));
        summary.setWorkflows(new ModelsWorkflowsConfig().when(new ModelsWorkflowWhen().addStartItem("prepare")));
        PersistentServer server = new PersistentServerImpl(summary);

        server.getSource().setImage("image-2");
        server.getWorkflows().getWhen().getStart().clear();

        assertEquals("image-1", server.getSource().getImage());
        assertEquals(List.of("prepare"), server.getWorkflows().getWhen().getStart());
    }

    @Test
    void givesEachCallerItsOwnPropertiesAndTags() {
        PersistentServer listed = new PersistentServerImpl(new ModelsPersistentServerSummary());
        PersistentServer embedded = new PersistentServerImpl(new ModelsPersistentServerInfo());

        for (PersistentServer server : List.of(listed, embedded)) {
            server.getProperties().put("key", "value");
            server.getTags().add("tag");

            assertEquals(Map.of(), server.getProperties());
            assertEquals(List.of(), server.getTags());
        }
    }

    @Test
    void getPlayerCount_neverReturnsNegativeCount() {
        ModelsPersistentServerSummary summary = new ModelsPersistentServerSummary();
        summary.setPlayerCount(-1);

        assertEquals(0, new PersistentServerImpl(summary).getPlayerCount());
        assertEquals(0, new PersistentServerImpl(new ModelsPersistentServerSummary()).getPlayerCount());
    }

    @Test
    void embeddedInfo_hasNoPriorityOrPlayerCount() {
        ModelsPersistentServerInfo info = new ModelsPersistentServerInfo();
        info.setId("persistent-1");
        info.setName("Survival");
        info.setType("SERVER");
        info.setMinMemory(512);
        info.setMaxMemory(1024);
        info.setMaxPlayers(50);
        info.setActive(false);
        info.setServerhostId("host-1");
        info.setCreatedAt("2026-04-22T00:00:00Z");
        info.setUpdatedAt("2026-04-23T00:00:00Z");
        info.setSource(new ModelsSourceConfig()
                .type(ModelsSourceConfig.TypeEnum.BLUEPRINT)
                .blueprint("blueprint-1"));
        info.setWorkflows(new ModelsWorkflowsConfig().addManualItem("backup"));

        PersistentServer server = new PersistentServerImpl(info);

        assertNull(server.getPriority());
        assertEquals(0, server.getPlayerCount());
        assertEquals("persistent-1", server.getPersistentServerId());
        assertEquals("Survival", server.getName());
        assertEquals(GroupServerType.SERVER, server.getType());
        assertEquals(512, server.getMinMemory());
        assertEquals(1024, server.getMaxMemory());
        assertEquals(50, server.getMaxPlayers());
        assertEquals(false, server.isActive());
        assertEquals("host-1", server.getServerhostId());
        assertEquals("2026-04-22T00:00:00Z", server.getCreatedAt());
        assertEquals("2026-04-23T00:00:00Z", server.getUpdatedAt());
        assertEquals("blueprint-1", server.getSource().getBlueprint());
        assertEquals(List.of("backup"), server.getWorkflows().getManual());
        assertNull(server.getWorkflows().getWhen());
    }

    @Test
    void missingValues_failOnlyWhenRequiredValueIsRead() {
        assertMissingValues(new PersistentServerImpl(new ModelsPersistentServerSummary()));
        assertMissingValues(new PersistentServerImpl(new ModelsPersistentServerInfo()));
    }

    @Test
    void getType_reportsUnknownType() {
        ModelsPersistentServerInfo info = new ModelsPersistentServerInfo();
        info.setType("LOBBY");

        assertFailure("Invalid persistent server type: LOBBY", new PersistentServerImpl(info)::getType);
    }

    private static void assertMissingValues(PersistentServer server) {
        assertFailure("Persistent server ID is null", server::getPersistentServerId);
        assertFailure("Persistent server name is null", server::getName);
        assertFailure("Persistent server type is null", server::getType);
        assertFailure("Created at timestamp is null", server::getCreatedAt);
        assertFailure("Updated at timestamp is null", server::getUpdatedAt);
        assertNull(server.getMinMemory());
        assertNull(server.getMaxMemory());
        assertNull(server.getMaxPlayers());
        assertNull(server.isActive());
        assertNull(server.getPriority());
        assertNull(server.getServerhostId());
        assertNull(server.getSource());
        assertNull(server.getWorkflows());
    }

    private static void assertFailure(String message, Runnable getter) {
        assertEquals(message, assertThrows(IllegalStateException.class, getter::run).getMessage());
    }
}
