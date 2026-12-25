package app.simplecloud.api;

import app.simplecloud.api.blueprint.CreateBlueprintRequest;
import app.simplecloud.api.blueprint.RuntimeConfig;
import app.simplecloud.api.group.CreateGroupRequest;
import app.simplecloud.api.group.GroupServerType;
import app.simplecloud.api.group.UpdateGroupRequest;
import app.simplecloud.api.persistentserver.CreatePersistentServerRequest;
import app.simplecloud.api.persistentserver.UpdatePersistentServerRequest;
import app.simplecloud.api.persistentserver.PersistentServerQuery;
import app.simplecloud.api.player.PlayerQuery;
import app.simplecloud.api.server.ServerQuery;
import app.simplecloud.api.server.ServerState;
import app.simplecloud.api.server.UpdateServerRequest;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.assertEquals;

class RequestPropertiesTest {

    @Test
    void builtRequestsKeepTheirPropertiesWhenAMapIsEdited() {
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

        List<Supplier<Map<String, Object>>> getters = List.of(
                createGroup::getProperties, updateGroup::getProperties, updateServer::getProperties,
                createPersistent::getProperties, updatePersistent::getProperties, runtime::getWith);
        for (Supplier<Map<String, Object>> getter : getters) {
            ((List<?>) getter.get().get("options")).clear();
            getter.get().clear();
            assertEquals(Map.of("options", List.of("nogui")), getter.get());
        }
    }

    @Test
    void builtRequestsKeepTheirListsWhenAListIsEdited() {
        var tags = new ArrayList<>(List.of("hub"));
        var createGroup = CreateGroupRequest.builder().name("lobby").tags(tags).build();
        var updateGroup = UpdateGroupRequest.builder().tags(tags).build();
        var createPersistent = CreatePersistentServerRequest.builder().name("lobby").tags(tags).build();
        var updatePersistent = UpdatePersistentServerRequest.builder().tags(tags).build();
        var createBlueprint = CreateBlueprintRequest.builder().workflowSteps(tags).build();

        tags.clear();

        List<Supplier<List<String>>> getters = List.of(createGroup::getTags, updateGroup::getTags,
                createPersistent::getTags, updatePersistent::getTags, createBlueprint::getWorkflowSteps);
        for (Supplier<List<String>> getter : getters) {
            getter.get().clear();
            assertEquals(List.of("hub"), getter.get());
        }
    }

    @Test
    void onlyTheFilterMethodsChangeAQuery() {
        var player = new UUID(0, 1);
        var servers = ServerQuery.create().filterByServerGroupId("group-1").filterByState(ServerState.AVAILABLE)
                .filterByServerGroupType(GroupServerType.PROXY).filterByServerGroupName("lobby")
                .filterByServerGroupTags("eu").filterByNumericalId(1);
        var persistentServers = PersistentServerQuery.create().filterByTags("eu");
        var players = PlayerQuery.create().filterByPlayerId(player);

        List<Supplier<List<?>>> getters = List.of(servers::getServerGroupIds, servers::getStates,
                servers::getServerGroupTypes, servers::getServerGroupNames, servers::getServerGroupTags,
                servers::getNumericalIds, persistentServers::getTags, players::getPlayerIds);
        getters.forEach(getter -> getter.get().clear());

        assertEquals(List.of(List.of("group-1"), List.of(ServerState.AVAILABLE), List.of(GroupServerType.PROXY),
                List.of("lobby"), List.of("eu"), List.of(1), List.of("eu"), List.of(player)),
                getters.stream().map(Supplier::get).toList());
    }
}
