package app.simplecloud.api.internal.web;

import app.simplecloud.api.group.DeploymentStrategy;
import app.simplecloud.api.group.Group;
import app.simplecloud.api.group.GroupServerType;
import app.simplecloud.api.group.ScalingMode;
import app.simplecloud.api.web.models.ModelsBlueprintInfo;
import app.simplecloud.api.web.models.ModelsScaleDownConfig;
import app.simplecloud.api.web.models.ModelsScalingConfig;
import app.simplecloud.api.web.models.ModelsScalingMode;
import app.simplecloud.api.web.models.ModelsServerGroupInfo;
import app.simplecloud.api.web.models.ModelsServerGroupSummary;
import app.simplecloud.api.web.models.ModelsSourceInfo;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

class HttpGroupMapperTest {

    @Test
    void embeddedGroupKeepsReadOnlyPropertiesAndTags() {
        var limits = new HashMap<String, Object>();
        limits.put("max", null);
        var tags = new ArrayList<>(List.of("hub"));
        var info = new ModelsServerGroupInfo().tags(tags).putPropertiesItem("limits", List.of(limits));

        Group group = HttpGroupMapper.fromInfo(info);
        tags.clear();
        limits.clear();

        assertEquals(List.of("hub"), group.getTags());
        assertThrows(UnsupportedOperationException.class, group.getTags()::clear);
        var savedLimits = (List<?>) group.getProperties().get("limits");
        var first = (Map<?, ?>) savedLimits.getFirst();
        assertEquals(Set.of("max"), first.keySet());
        assertNull(first.get("max"));
        assertThrows(UnsupportedOperationException.class, first::clear);
        assertThrows(UnsupportedOperationException.class, savedLimits::clear);
        assertThrows(UnsupportedOperationException.class, group.getProperties()::clear);
    }

    @Test
    void serversModeMapsToPlayers() {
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

        Group group = HttpGroupMapper.fromSummary(summary);

        assertNotNull(group.getScaling());
        assertEquals(ScalingMode.PLAYERS, group.getScaling().getScalingMode());
    }

    @Test
    void editingScalingForAnUpdateLeavesTheGroupUnchanged() {
        var scaling = new ModelsScalingConfig().minServers(2)
                .scaleDown(new ModelsScaleDownConfig().idleTime("5m"));
        Group group = HttpGroupMapper.fromSummary(new ModelsServerGroupSummary().scaling(scaling));

        var edit = group.getScaling();
        edit.setMinServers(8);
        edit.getScaleDown().setIdleTime("1h");

        assertEquals(8, edit.getMinServers());
        assertEquals(2, group.getScaling().getMinServers());
        assertEquals("5m", group.getScaling().getScaleDown().getIdleTime());
    }

    @Test
    void editingSourceAndDeploymentLeavesTheEmbeddedGroupUnchanged() {
        ModelsSourceInfo source = new ModelsSourceInfo()
                .type("blueprint")
                .blueprint(new ModelsBlueprintInfo().id("bp-1"));
        ModelsServerGroupInfo info = new ModelsServerGroupInfo()
                .source(source)
                .deploymentStrategy("whitelist")
                .putDeploymentConfigItem("hosts", List.of(Map.of("name", "host-1")));

        Group group = HttpGroupMapper.fromInfo(info);

        assertNull(group.getMaxPlayers());
        group.getSource().setBlueprint("other");
        var deployment = group.getDeployment();
        deployment.setStrategy(DeploymentStrategy.BLACKLIST);
        deployment.getHosts()[0].setName("other");

        assertEquals("bp-1", group.getSource().getBlueprint());
        assertEquals(DeploymentStrategy.WHITELIST, group.getDeployment().getStrategy());
        assertEquals("host-1", group.getDeployment().getHosts()[0].getName());
    }

    @Test
    void invalidEmbeddedScalingOnlyFailsWhenThePluginReadsIt() {
        var info = new ModelsServerGroupInfo().name("lobby").putScalingConfigItem("scaling_mode", "");

        Group group = HttpGroupMapper.fromInfo(info);

        assertEquals("lobby", group.getName());
        assertThrows(IllegalArgumentException.class, group::getScaling);
    }
}
