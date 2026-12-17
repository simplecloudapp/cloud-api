package app.simplecloud.api.internal.web;

import app.simplecloud.api.group.DeploymentStrategy;
import app.simplecloud.api.group.Group;
import app.simplecloud.api.group.GroupServerType;
import app.simplecloud.api.group.ScalingMode;
import app.simplecloud.api.web.models.ModelsBlueprintInfo;
import app.simplecloud.api.web.models.ModelsScalingConfig;
import app.simplecloud.api.web.models.ModelsScalingMode;
import app.simplecloud.api.web.models.ModelsServerGroupInfo;
import app.simplecloud.api.web.models.ModelsServerGroupSummary;
import app.simplecloud.api.web.models.ModelsSourceInfo;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

class HttpGroupMapperTest {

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
    void embeddedGroupKeepsBlueprintAndEditableDeployment() {
        ModelsSourceInfo source = new ModelsSourceInfo()
                .type("blueprint")
                .blueprint(new ModelsBlueprintInfo().id("bp-1"));
        ModelsServerGroupInfo info = new ModelsServerGroupInfo()
                .source(source)
                .deploymentStrategy("whitelist")
                .putDeploymentConfigItem("hosts", List.of(Map.of("name", "host-1")));

        Group group = HttpGroupMapper.fromInfo(info);

        assertNull(group.getMaxPlayers());
        assertEquals("bp-1", group.getSource().getBlueprint());
        assertEquals(DeploymentStrategy.WHITELIST, group.getDeployment().getStrategy());
        assertEquals("host-1", group.getDeployment().getHosts()[0].getName());
        group.getDeployment().setStrategy(DeploymentStrategy.BLACKLIST);
        assertEquals(DeploymentStrategy.BLACKLIST, group.getDeployment().getStrategy());
    }

    @Test
    void invalidEmbeddedScalingOnlyFailsWhenThePluginReadsIt() {
        var info = new ModelsServerGroupInfo().name("lobby").putScalingConfigItem("scaling_mode", "");

        Group group = HttpGroupMapper.fromInfo(info);

        assertEquals("lobby", group.getName());
        assertThrows(IllegalArgumentException.class, group::getScaling);
    }
}
