package app.simplecloud.api.internal.group;

import app.simplecloud.api.group.DeploymentConfig;
import app.simplecloud.api.group.DeploymentStrategy;
import app.simplecloud.api.group.Group;
import app.simplecloud.api.group.GroupServerType;
import app.simplecloud.api.group.ScalingConfig;
import app.simplecloud.api.group.ScalingMode;
import app.simplecloud.api.group.SourceType;
import app.simplecloud.api.web.models.ModelsBlueprintInfo;
import app.simplecloud.api.web.models.ModelsDeploymentConfig;
import app.simplecloud.api.web.models.ModelsDeploymentHost;
import app.simplecloud.api.web.models.ModelsScaleDownConfig;
import app.simplecloud.api.web.models.ModelsScalingConfig;
import app.simplecloud.api.web.models.ModelsScalingMode;
import app.simplecloud.api.web.models.ModelsServerGroupInfo;
import app.simplecloud.api.web.models.ModelsServerGroupSummary;
import app.simplecloud.api.web.models.ModelsSourceConfig;
import app.simplecloud.api.web.models.ModelsSourceInfo;
import app.simplecloud.api.web.models.ModelsWorkflowWhen;
import app.simplecloud.api.web.models.ModelsWorkflowsConfig;
import com.google.gson.JsonSyntaxException;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GroupImplTest {

    @Test
    void getScaling_mapsServersModeToPlayers() {
        ModelsScalingConfig scaling = new ModelsScalingConfig();
        scaling.setMinServers(1);
        scaling.setMaxServers(2);
        scaling.setAvailableSlots(25);
        scaling.setPlayerThreshold(java.math.BigDecimal.valueOf(0.75));
        scaling.setScalingMode(ModelsScalingMode.fromValue("SERVERS"));

        ModelsServerGroupSummary summary = new ModelsServerGroupSummary();
        summary.setServerGroupId("group-1");
        summary.setName("Lobby");
        summary.setType(GroupServerType.SERVER.name());
        summary.setScaling(scaling);
        summary.setCreatedAt("2026-04-22T00:00:00Z");
        summary.setUpdatedAt("2026-04-22T00:00:00Z");

        Group group = new GroupImpl(summary);

        assertNotNull(group.getScaling());
        assertEquals(ScalingMode.PLAYERS, group.getScaling().getScalingMode());
    }

    @Test
    void summary_providesAllValues() {
        ModelsServerGroupSummary summary = new ModelsServerGroupSummary();
        summary.setServerGroupId("group-1");
        summary.setName("Lobby");
        summary.setType("PROXY");
        summary.setMinMemory(512);
        summary.setMaxMemory(1024);
        summary.setMaxPlayers(50);
        summary.setActive(true);
        summary.setPriority(3);
        summary.setCreatedAt("2026-04-22T00:00:00Z");
        summary.setUpdatedAt("2026-04-23T00:00:00Z");
        summary.setDeployment(new ModelsDeploymentConfig()
                .strategy("whitelist")
                .addHostsItem(new ModelsDeploymentHost().name("host-1").priority(7))
                .addHostsItem(new ModelsDeploymentHost().name("host-2")));
        summary.setSource(new ModelsSourceConfig()
                .type(ModelsSourceConfig.TypeEnum.BLUEPRINT)
                .blueprint("blueprint-1"));
        summary.setWorkflows(new ModelsWorkflowsConfig()
                .addManualItem("backup")
                .when(new ModelsWorkflowWhen().addStartItem("prepare").addStopItem("save")));

        Group group = new GroupImpl(summary);

        assertEquals("group-1", group.getServerGroupId());
        assertEquals("Lobby", group.getName());
        assertEquals(GroupServerType.PROXY, group.getType());
        assertEquals(512, group.getMinMemory());
        assertEquals(1024, group.getMaxMemory());
        assertEquals(50, group.getMaxPlayers());
        assertEquals(true, group.isActive());
        assertEquals(3, group.getPriority());
        assertEquals("2026-04-22T00:00:00Z", group.getCreatedAt());
        assertEquals("2026-04-23T00:00:00Z", group.getUpdatedAt());

        DeploymentConfig deployment = group.getDeployment();
        assertEquals(DeploymentStrategy.WHITELIST, deployment.getStrategy());
        assertEquals("host-1", deployment.getHosts()[0].getName());
        assertEquals(7, deployment.getHosts()[0].getPriority());
        assertEquals(0, deployment.getHosts()[1].getPriority());

        assertEquals(SourceType.BLUEPRINT, group.getSource().getType());
        assertEquals("blueprint-1", group.getSource().getBlueprint());
        assertNull(group.getSource().getImage());

        assertEquals(List.of("backup"), group.getWorkflows().getManual());
        assertEquals(List.of("prepare"), group.getWorkflows().getWhen().getStart());
        assertEquals(List.of("save"), group.getWorkflows().getWhen().getStop());
    }

    @Test
    void summaryWithEmptyConfigs_usesDefaults() {
        ModelsServerGroupSummary summary = new ModelsServerGroupSummary();
        summary.setDeployment(new ModelsDeploymentConfig().strategy("unheard-of").hosts(null));
        summary.setScaling(new ModelsScalingConfig().scaleDown(new ModelsScaleDownConfig()));
        summary.setSource(new ModelsSourceConfig());
        summary.setWorkflows(new ModelsWorkflowsConfig().manual(null));

        Group group = new GroupImpl(summary);

        assertNull(group.getDeployment().getStrategy());
        assertEquals(0, group.getDeployment().getHosts().length);
        ScalingConfig scaling = group.getScaling();
        assertEquals(0, scaling.getMinServers());
        assertEquals(0, scaling.getMaxServers());
        assertEquals(0, scaling.getAvailableSlots());
        assertFalse(scaling.hasPlayerThreshold());
        assertNull(scaling.getScalingMode());
        assertNull(scaling.getScaleDown().getIdleTime());
        assertFalse(scaling.getScaleDown().hasIgnorePlayers());
        assertNull(group.getSource().getType());
        assertNull(group.getWorkflows().getManual());
        assertNull(group.getWorkflows().getWhen());
    }

    @Test
    void summaryWithNullHost_failsOnlyWhenDeploymentIsRead() {
        ModelsServerGroupSummary summary = new ModelsServerGroupSummary();
        summary.setName("Lobby");
        summary.setDeployment(new ModelsDeploymentConfig().addHostsItem(null));

        Group group = new GroupImpl(summary);

        assertEquals("Lobby", group.getName());
        assertThrows(NullPointerException.class, group::getDeployment);
        assertThrows(NullPointerException.class, group::getDeployment);
    }

    @Test
    void summaryWithMissingValues_failsOnlyWhenRequiredValueIsRead() {
        Group group = new GroupImpl(new ModelsServerGroupSummary());

        assertMissing("Server group ID is null", group::getServerGroupId);
        assertMissing("Group name is null", group::getName);
        assertMissing("Group type is null", group::getType);
        assertMissing("Created at timestamp is null", group::getCreatedAt);
        assertMissing("Updated at timestamp is null", group::getUpdatedAt);
        assertNull(group.getMinMemory());
        assertNull(group.getMaxMemory());
        assertNull(group.getMaxPlayers());
        assertNull(group.isActive());
        assertNull(group.getPriority());
        assertNull(group.getDeployment());
        assertNull(group.getScaling());
        assertNull(group.getSource());
        assertNull(group.getWorkflows());
        assertTrue(group.getProperties().isEmpty());
        assertTrue(group.getTags().isEmpty());
    }

    @Test
    void getType_reportsUnknownType() {
        ModelsServerGroupSummary summary = new ModelsServerGroupSummary();
        summary.setType("LOBBY");
        Group group = new GroupImpl(summary);

        IllegalStateException exception = assertThrows(IllegalStateException.class, group::getType);

        assertEquals("Invalid group type: LOBBY", exception.getMessage());
        assertNotNull(exception.getCause());
    }

    @Test
    void summary_givesEachCallerItsOwnConfigs() {
        ModelsServerGroupSummary summary = new ModelsServerGroupSummary();
        summary.setScaling(new ModelsScalingConfig().maxServers(2).scaleDown(new ModelsScaleDownConfig().idleTime("5m")));
        summary.setDeployment(new ModelsDeploymentConfig().addHostsItem(new ModelsDeploymentHost().name("host-1")));
        summary.setSource(new ModelsSourceConfig().blueprint("blueprint-1"));
        summary.setWorkflows(new ModelsWorkflowsConfig().addManualItem("backup"));
        Group group = new GroupImpl(summary);

        group.getScaling().setMaxServers(9);
        group.getScaling().getScaleDown().setIdleTime("1h");
        group.getDeployment().getHosts()[0].setName("host-2");
        group.getSource().setBlueprint("blueprint-2");
        group.getWorkflows().getManual().add("restart");

        assertEquals(2, group.getScaling().getMaxServers());
        assertEquals("5m", group.getScaling().getScaleDown().getIdleTime());
        assertEquals("host-1", group.getDeployment().getHosts()[0].getName());
        assertEquals("blueprint-1", group.getSource().getBlueprint());
        assertEquals(List.of("backup"), group.getWorkflows().getManual());
    }

    @Test
    void givesEachCallerItsOwnPropertiesAndTags() {
        ModelsServerGroupSummary summary = new ModelsServerGroupSummary();
        summary.putPropertiesItem("modes", new ArrayList<>(List.of("solo")));
        summary.addTagsItem("eu");
        ModelsServerGroupInfo info = new ModelsServerGroupInfo();
        info.putPropertiesItem("modes", new ArrayList<>(List.of("solo")));
        info.addTagsItem("eu");

        for (Group group : List.of(new GroupImpl(summary), new GroupImpl(info))) {
            ((List<?>) group.getProperties().get("modes")).clear();
            group.getProperties().clear();
            group.getTags().clear();

            assertEquals(Map.of("modes", List.of("solo")), group.getProperties());
            assertEquals(List.of("eu"), group.getTags());
        }
    }

    @Test
    void summaryWithNullCollections_returnsNull() {
        ModelsServerGroupSummary summary = new ModelsServerGroupSummary();
        summary.setProperties(null);
        summary.setTags(null);

        Group group = new GroupImpl(summary);

        assertNull(group.getProperties());
        assertNull(group.getTags());
    }

    @Test
    void embeddedInfo_readsConfigsFromMapsAndLeavesUnsentValuesNull() {
        ModelsServerGroupInfo info = new ModelsServerGroupInfo();
        info.setId("group-1");
        info.setName("Lobby");
        info.setType("SERVER");
        info.setCreatedAt("2026-04-22T00:00:00Z");
        info.setUpdatedAt("2026-04-23T00:00:00Z");
        info.setDeploymentStrategy("BLACKLIST");
        info.setDeploymentConfig(Map.of(
                "strategy", "WHITELIST",
                "hosts", List.of(Map.of("name", "host-1", "priority", 7.0))));
        info.setScalingConfig(Map.of(
                "min_servers", 1.0,
                "max_servers", 4.0,
                "available_slots", 20.0,
                "player_threshold", 0.1,
                "scaling_mode", "SLOTS",
                "scale_down", Map.of("idle_time", "5m", "ignore_players", false)));
        info.setSource(new ModelsSourceInfo()
                .type("blueprint")
                .blueprint(new ModelsBlueprintInfo().id("blueprint-1").name("Paper"))
                .image("image-1"));
        info.setWorkflowsConfig(Map.of("when", Map.of("start", List.of("prepare"))));

        Group group = new GroupImpl(info);

        assertEquals("group-1", group.getServerGroupId());
        assertEquals("Lobby", group.getName());
        assertEquals(GroupServerType.SERVER, group.getType());
        assertEquals("2026-04-22T00:00:00Z", group.getCreatedAt());
        assertEquals("2026-04-23T00:00:00Z", group.getUpdatedAt());
        assertNull(group.getMinMemory());
        assertNull(group.getMaxMemory());
        assertNull(group.getMaxPlayers());
        assertNull(group.isActive());
        assertNull(group.getPriority());

        assertEquals(DeploymentStrategy.WHITELIST, group.getDeployment().getStrategy());
        assertEquals("host-1", group.getDeployment().getHosts()[0].getName());
        assertEquals(7, group.getDeployment().getHosts()[0].getPriority());

        ScalingConfig scaling = group.getScaling();
        assertEquals(1, scaling.getMinServers());
        assertEquals(4, scaling.getMaxServers());
        assertEquals(20, scaling.getAvailableSlots());
        assertEquals(0.1, scaling.getPlayerThreshold());
        assertEquals(ScalingMode.SLOTS, scaling.getScalingMode());
        assertEquals("5m", scaling.getScaleDown().getIdleTime());
        assertTrue(scaling.getScaleDown().hasIgnorePlayers());

        assertEquals(SourceType.BLUEPRINT, group.getSource().getType());
        assertEquals("blueprint-1", group.getSource().getBlueprint());
        assertEquals("image-1", group.getSource().getImage());

        assertEquals(List.of(), group.getWorkflows().getManual());
        assertEquals(List.of("prepare"), group.getWorkflows().getWhen().getStart());
        assertEquals(List.of(), group.getWorkflows().getWhen().getStop());
    }

    @Test
    void embeddedInfoWithoutStrategyInMap_usesSeparateStrategy() {
        ModelsServerGroupInfo hostsOnly = new ModelsServerGroupInfo();
        hostsOnly.setDeploymentStrategy("BLACKLIST");
        hostsOnly.setDeploymentConfig(Map.of("hosts", List.of(Map.of("name", "host-1"))));
        ModelsServerGroupInfo emptyMap = new ModelsServerGroupInfo();
        emptyMap.setDeploymentStrategy("BLACKLIST");

        DeploymentConfig hostsOnlyDeployment = new GroupImpl(hostsOnly).getDeployment();
        DeploymentConfig emptyMapDeployment = new GroupImpl(emptyMap).getDeployment();

        assertEquals(DeploymentStrategy.BLACKLIST, hostsOnlyDeployment.getStrategy());
        assertEquals("host-1", hostsOnlyDeployment.getHosts()[0].getName());
        assertEquals(DeploymentStrategy.BLACKLIST, emptyMapDeployment.getStrategy());
        assertEquals(0, emptyMapDeployment.getHosts().length);
    }

    @Test
    void embeddedInfoWithMissingValues_failsOnlyWhenRequiredValueIsRead() {
        ModelsServerGroupInfo info = new ModelsServerGroupInfo();
        info.setWorkflowsConfig(null);

        Group group = new GroupImpl(info);

        assertMissing("Server group ID is null", group::getServerGroupId);
        assertMissing("Group name is null", group::getName);
        assertMissing("Group type is null", group::getType);
        assertMissing("Created at timestamp is null", group::getCreatedAt);
        assertMissing("Updated at timestamp is null", group::getUpdatedAt);
        assertNull(group.getDeployment());
        assertNull(group.getScaling());
        assertNull(group.getSource());
        assertNull(group.getWorkflows());
    }

    @Test
    void embeddedInfoWithInvalidConfigs_failsOnEachReadOfThatConfig() {
        ModelsServerGroupInfo info = new ModelsServerGroupInfo();
        info.setName("Lobby");
        info.setDeploymentConfig(Map.of("hosts", "host-1"));
        info.setScalingConfig(Map.of("scaling_mode", "FASTEST"));
        info.setSource(new ModelsSourceInfo().type("archive"));
        info.setWorkflowsConfig(Map.of("manual", "backup"));

        Group group = new GroupImpl(info);

        assertEquals("Lobby", group.getName());
        for (int read = 0; read < 2; read++) {
            assertThrows(JsonSyntaxException.class, group::getDeployment);
            assertThrows(JsonSyntaxException.class, group::getWorkflows);
            IllegalArgumentException scaling = assertThrows(IllegalArgumentException.class, group::getScaling);
            assertEquals("Unexpected value 'FASTEST'", scaling.getMessage());
            IllegalArgumentException source = assertThrows(IllegalArgumentException.class, group::getSource);
            assertEquals("Unexpected value 'archive'", source.getMessage());
        }
    }

    @Test
    void embeddedInfoWithInvalidIntegers_failsInsteadOfTruncating() {
        for (double invalidInteger : new double[]{1.5, 3_000_000_000.0}) {
            ModelsServerGroupInfo info = new ModelsServerGroupInfo();
            info.setScalingConfig(Map.of("min_servers", invalidInteger));

            assertThrows(JsonSyntaxException.class, new GroupImpl(info)::getScaling);
        }
    }

    private static void assertMissing(String message, Runnable getter) {
        assertEquals(message, assertThrows(IllegalStateException.class, getter::run).getMessage());
    }
}
