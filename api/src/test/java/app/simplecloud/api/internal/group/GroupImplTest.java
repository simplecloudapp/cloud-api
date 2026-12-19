package app.simplecloud.api.internal.group;

import app.simplecloud.api.group.Group;
import app.simplecloud.api.group.GroupServerType;
import app.simplecloud.api.group.ScalingConfig;
import app.simplecloud.api.group.ScalingMode;
import app.simplecloud.api.web.models.ModelsScalingConfig;
import app.simplecloud.api.web.models.ModelsScalingMode;
import app.simplecloud.api.web.models.ModelsServerGroupSummary;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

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
    @SuppressWarnings("unchecked")
    void returnsReadOnlyPropertiesAndTagsAndConfigurationsThePluginMayChange() {
        ModelsScalingConfig scaling = new ModelsScalingConfig();
        scaling.setMaxServers(2);
        Map<String, Object> motd = new LinkedHashMap<>();
        motd.put("lines", new ArrayList<>(List.of("hello")));
        ModelsServerGroupSummary summary = new ModelsServerGroupSummary();
        summary.setServerGroupId("group-1");
        summary.setName("Lobby");
        summary.setType(GroupServerType.SERVER.name());
        summary.setScaling(scaling);
        summary.setProperties(new LinkedHashMap<>(Map.of("motd", motd)));
        summary.setTags(new ArrayList<>(List.of("main")));

        Group group = new GroupImpl(summary);

        Map<String, Object> readMotd = (Map<String, Object>) group.getProperties().get("motd");
        assertThrows(UnsupportedOperationException.class, () -> group.getProperties().put("other", 1));
        assertThrows(UnsupportedOperationException.class, () -> readMotd.put("other", 1));
        assertThrows(UnsupportedOperationException.class, () -> ((List<Object>) readMotd.get("lines")).add("other"));
        assertThrows(UnsupportedOperationException.class, () -> group.getTags().add("other"));
        ScalingConfig changed = group.getScaling();
        changed.setMaxServers(40);
        assertEquals(2, group.getScaling().getMaxServers());
    }
}
