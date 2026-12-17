package app.simplecloud.api;

import app.simplecloud.api.blueprint.RuntimeConfig;
import app.simplecloud.api.group.CreateGroupRequest;
import app.simplecloud.api.group.UpdateGroupRequest;
import app.simplecloud.api.persistentserver.CreatePersistentServerRequest;
import app.simplecloud.api.persistentserver.UpdatePersistentServerRequest;
import app.simplecloud.api.persistentserver.PersistentServerQuery;
import app.simplecloud.api.server.ServerQuery;
import app.simplecloud.api.server.UpdateServerRequest;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class RequestPropertiesTest {

    @Test
    void builtRequestsKeepReadOnlySnapshotsOfCallerMaps() {
        var options = new ArrayList<>(List.of("nogui"));
        var input = new HashMap<String, Object>();
        input.put("options", options);

        var createGroup = CreateGroupRequest.builder().name("lobby").properties(input).build();
        var updateGroup = UpdateGroupRequest.builder().properties(input).build();
        var updateServer = UpdateServerRequest.builder().properties(input).build();
        var createPersistent = CreatePersistentServerRequest.builder().name("hub").properties(input).build();
        var updatePersistent = UpdatePersistentServerRequest.builder().properties(input).build();
        var runtime = RuntimeConfig.builder().with(input).build();

        input.clear();
        options.clear();

        assertReadOnlySnapshot(createGroup.getProperties());
        assertReadOnlySnapshot(updateGroup.getProperties());
        assertReadOnlySnapshot(updateServer.getProperties());
        assertReadOnlySnapshot(createPersistent.getProperties());
        assertReadOnlySnapshot(updatePersistent.getProperties());
        assertReadOnlySnapshot(runtime.getWith());
    }

    @Test
    void builtRequestsKeepTheirTagsWhenTheCallerEditsTheInput() {
        var tags = new ArrayList<>(List.of("hub"));
        var createGroup = CreateGroupRequest.builder().name("lobby").tags(tags).build();
        var updateGroup = UpdateGroupRequest.builder().tags(tags).build();
        var createPersistent = CreatePersistentServerRequest.builder().name("lobby").tags(tags).build();
        var updatePersistent = UpdatePersistentServerRequest.builder().tags(tags).build();

        tags.clear();

        for (var saved : List.of(createGroup.getTags(), updateGroup.getTags(),
                createPersistent.getTags(), updatePersistent.getTags())) {
            assertEquals(List.of("hub"), saved);
            assertThrows(UnsupportedOperationException.class, saved::clear);
        }
    }

    @Test
    void onlyTheFilterMethodsCanAddTagsToQueries() {
        var persistent = PersistentServerQuery.create().filterByTags("lobby");
        var servers = ServerQuery.create().filterByServerGroupTags("lobby");
        assertThrows(UnsupportedOperationException.class, persistent.getTags()::clear);
        assertThrows(UnsupportedOperationException.class, servers.getServerGroupTags()::clear);

        persistent.filterByTags("game");
        servers.filterByServerGroupTags("game");
        assertEquals(List.of("lobby", "game"), persistent.getTags());
        assertEquals(List.of("lobby", "game"), servers.getServerGroupTags());
    }

    private static void assertReadOnlySnapshot(Map<String, Object> snapshot) {
        assertEquals(Map.of("options", List.of("nogui")), snapshot);
        assertThrows(UnsupportedOperationException.class, snapshot::clear);
        var options = (List<?>) snapshot.get("options");
        assertThrows(UnsupportedOperationException.class, options::clear);
    }
}
