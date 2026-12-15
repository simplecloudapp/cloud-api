package app.simplecloud.api.internal.state;

import app.simplecloud.api.group.GroupQuery;
import app.simplecloud.api.persistentserver.PersistentServerQuery;
import app.simplecloud.api.server.Server;
import app.simplecloud.api.server.ServerQuery;
import build.buf.gen.simplecloud.controller.v2.*;
import org.junit.jupiter.api.Test;

import java.util.List;

import static app.simplecloud.api.internal.state.StateFixture.*;
import static org.junit.jupiter.api.Assertions.*;

class NetworkViewTest {
    @Test
    void listsAndLookupsUseControllerOrderParentFiltersAndFreshObjects() {
        var view = new NetworkView("network", NetworkCopy.from(snapshot()));
        List<Server> servers = view.listServers(null);
        assertEquals(List.of(2, 1), servers.stream().map(Server::getNumericalId).toList());
        assertEquals("1970-01-01T00:00:00.1234Z", servers.getFirst().getUpdatedAt());
        assertEquals("hub", servers.getFirst().getGroup().getName());
        assertEquals(2, servers.getFirst().getGroup().getScaling().getMinServers());
        assertNull(servers.getFirst().getGroup().getMaxPlayers());
        assertEquals("world:latest", servers.getLast().getPersistentServer().getSource().getImage());
        assertEquals("1970-01-01T00:00:00.123456789Z", servers.getLast().getLastActivity());
        assertEquals(0.25, servers.getLast().getCpuUsage());
        assertEquals(9, view.findPersistentServerByName("world").getPlayerCount());
        assertEquals(1, view.listServers(ServerQuery.create().sortBy("numerical_id")).getFirst().getNumericalId());
        var query = ServerQuery.create().filterByServerGroupTags("none", "world").filterByNumericalId(1);
        assertEquals("world", view.listServers(query).getFirst().getServerBase().getName());
        assertTrue(view.listPersistentServers(PersistentServerQuery.create().filterByActive(false)).isEmpty());
        var group = view.listGroups(GroupQuery.create().filterByTag("hub").limit(1)).getFirst();
        assertEquals(StateModels.id(id(5)), group.getSource().getBlueprint());
        group.getProperties().clear();
        assertEquals("normal", view.findGroupByName("hub").getProperties().get("mode"));
    }

    @Test
    void oneBatchReplacesParentsAndDeletesRowsWithoutChangingPriorReads() {
        var snapshot = snapshot();
        var original = NetworkCopy.from(snapshot);
        var batch = StateBatch.newBuilder().setHistoryId(3).setBaseRevision(4).setRevision(7)
                .addServerGroups(snapshot.getServerGroups(0).toBuilder().setName("spawn").setContentHash(17))
                .addDeletedServerIds(SECOND).addDeletedPersistentServerIds(PERSISTENT).build();
        var next = original.apply(batch);
        assertEquals(17 ^ 13, next.checksum());
        assertEquals(11 ^ 12 ^ 13 ^ 14, original.checksum());
        var view = new NetworkView("network", next);
        assertEquals("spawn", view.findServerById(StateModels.id(FIRST)).getGroup().getName());
        assertNull(view.findServerById(StateModels.id(SECOND)));
        assertTrue(view.listPersistentServers(null).isEmpty());
        assertEquals(0, new NetworkView("network", original.withMetrics(List.of()))
                .findPersistentServerByName("world").getPlayerCount());
    }
}
