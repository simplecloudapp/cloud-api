package app.simplecloud.api.internal.server;

import app.simplecloud.api.CloudApiOptions;
import app.simplecloud.api.base.ServerBase;
import app.simplecloud.api.group.Group;
import app.simplecloud.api.internal.cache.NoOpQueryCache;
import app.simplecloud.api.internal.group.GroupApiImpl;
import app.simplecloud.api.internal.networkcopy.LocalControllerWithCopy;
import app.simplecloud.api.internal.persistentserver.PersistentServerApiImpl;
import app.simplecloud.api.internal.web.ApiClients;
import app.simplecloud.api.persistentserver.PersistentServer;
import app.simplecloud.api.server.Server;
import app.simplecloud.api.web.JSON;
import build.buf.gen.simplecloud.controller.v2.NetworkState;
import build.buf.gen.simplecloud.controller.v2.StateCopyMode;
import build.buf.gen.simplecloud.controller.v2.StatePersistentServer;
import build.buf.gen.simplecloud.controller.v2.StatePulse;
import build.buf.gen.simplecloud.controller.v2.StateServer;
import build.buf.gen.simplecloud.controller.v2.StateServerGroup;
import build.buf.gen.simplecloud.controller.v2.StateServerMetrics;
import com.google.protobuf.ByteString;
import okhttp3.mockwebserver.MockResponse;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static app.simplecloud.api.internal.networkcopy.StateMessages.buildStatePersistentServer;
import static app.simplecloud.api.internal.networkcopy.StateMessages.buildStateServerGroup;
import static app.simplecloud.api.internal.networkcopy.StateMessages.toUuidBytes;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNotSame;

class ServerFromCopyTest {

    private static final String NETWORK_ID = "0d000000-0000-4000-8000-000000000001";
    private static final String LOBBY_GROUP_ID = "0a000000-0000-4000-8000-000000000301";
    private static final String GAME_GROUP_ID = "0b000000-0000-4000-8000-000000000302";
    private static final String PERSISTENT_SERVER_ID = "0c000000-0000-4000-8000-000000000401";
    private static final String SERVERHOST_ID = "0e000000-0000-4000-8000-000000000601";
    private static final String SCALING_JSON = "{\"min_servers\":1,\"max_servers\":4,\"scaling_mode\":\"SLOTS\",\"available_slots\":5,"
            + "\"player_threshold\":0.8,\"scale_down\":{\"idle_time\":\"5m\",\"ignore_players\":true}}";

    @Test
    void aServerShowsTheGroupAndPersistentServerOfTheLists() throws IOException, InterruptedException {
        try (LocalControllerWithCopy localController = startAnswering(buildSnapshot())) {
            CloudApiOptions options = buildOptions(localController);
            ServerApiImpl serverApi = new ServerApiImpl(options, new NoOpQueryCache(), ApiClients.create(options), Runnable::run, localController.getSynchronizer());
            GroupApiImpl groupApi = new GroupApiImpl(options, new NoOpQueryCache(), ApiClients.create(options), Runnable::run, localController.getSynchronizer());
            PersistentServerApiImpl persistentServerApi =
                    new PersistentServerApiImpl(options, new NoOpQueryCache(), ApiClients.create(options), Runnable::run, localController.getSynchronizer());

            List<Server> servers = serverApi.getAllServers().join();
            Map<String, Group> groupsById = new HashMap<>();
            groupApi.getAllGroups().join().forEach(group -> groupsById.put(group.getServerGroupId(), group));
            Map<String, PersistentServer> persistentServersById = new HashMap<>();
            persistentServerApi.getAllPersistentServers().join()
                    .forEach(persistentServer -> persistentServersById.put(persistentServer.getPersistentServerId(), persistentServer));

            assertFalse(servers.isEmpty());
            for (Server server : servers) {
                assertEquals(describe(groupsById.get(server.getServerGroupId())), describe(server.getGroup()), server.getServerId());
                assertEquals(describe(persistentServersById.get(server.getPersistentServerId())), describe(server.getPersistentServer()), server.getServerId());
                if (server.getServerGroupId() != null) {
                    assertNotNull(server.getGroup().getMinMemory(), server.getServerId());
                }
                if (server.getPersistentServerId() != null) {
                    assertNotNull(server.getPersistentServer().getPriority(), server.getServerId());
                }
            }
        }
    }

    @Test
    void eachReadGetsItsOwnGroup() throws IOException, InterruptedException {
        try (LocalControllerWithCopy localController = startAnswering(buildSnapshot())) {
            CloudApiOptions options = buildOptions(localController);
            ServerApiImpl serverApi = new ServerApiImpl(options, new NoOpQueryCache(), ApiClients.create(options), Runnable::run, localController.getSynchronizer());

            Server readByPluginA = serverApi.getAllServers().join().getFirst();
            readByPluginA.getGroup().getTags().add("changed locally by plugin A");
            Server readByPluginB = serverApi.getServerById(readByPluginA.getServerId()).join();

            assertNotSame(readByPluginA.getGroup(), readByPluginB.getGroup());
            assertFalse(readByPluginB.getGroup().getTags().contains("changed locally by plugin A"));
        }
    }

    private static NetworkState buildSnapshot() {
        StateServerGroup lobbyGroup = buildStateServerGroup(LOBBY_GROUP_ID, "lobby", "2026-11-17T09:00:00Z").toBuilder()
                .setMinMemory(512)
                .setMaxMemory(1024)
                .setPriority(2)
                .setActive(true)
                .addTags("hub")
                .setPropertiesJson(ByteString.copyFromUtf8("{\"motd\":\"hello\"}"))
                .setScalingJson(ByteString.copyFromUtf8(SCALING_JSON))
                .build();
        StatePersistentServer persistentServer = buildStatePersistentServer(PERSISTENT_SERVER_ID, "survival", "2026-11-17T09:00:00Z").toBuilder()
                .setMinMemory(1024)
                .setPriority(7)
                .setActive(true)
                .setServerhostId(toUuidBytes(SERVERHOST_ID))
                .build();
        StateServer persistentServerServer = buildStateServer("00000000-0000-4000-8000-000000000203").toBuilder()
                .setPersistentServerId(toUuidBytes(PERSISTENT_SERVER_ID))
                .build();
        return NetworkState.newBuilder()
                .setHistoryId(1)
                .setRevision(5)
                .addServerGroups(lobbyGroup)
                .addServerGroups(buildStateServerGroup(GAME_GROUP_ID, "game", "2026-11-17T09:00:00Z"))
                .addPersistentServers(persistentServer)
                .addServers(buildStateServer("00000000-0000-4000-8000-000000000201").toBuilder().setServerGroupId(toUuidBytes(LOBBY_GROUP_ID)).build())
                .addServers(buildStateServer("00000000-0000-4000-8000-000000000202").toBuilder().setServerGroupId(toUuidBytes(GAME_GROUP_ID)).build())
                .addServers(persistentServerServer)
                .addMetrics(StateServerMetrics.newBuilder().setServerId(persistentServerServer.getId()).setPlayerCount(3).build())
                .build();
    }

    private static StateServer buildStateServer(String id) {
        return StateServer.newBuilder()
                .setId(toUuidBytes(id))
                .setNumericalId(1)
                .setState("AVAILABLE")
                .setPropertiesJson(ByteString.copyFromUtf8("{}"))
                .build();
    }

    private static LocalControllerWithCopy startAnswering(NetworkState snapshot) throws IOException, InterruptedException {
        LocalControllerWithCopy localController =
                new LocalControllerWithCopy(NETWORK_ID, () -> snapshot, route -> new MockResponse().setResponseCode(500));
        StatePulse pulse = StatePulse.newBuilder()
                .setHistoryId(snapshot.getHistoryId())
                .setRevision(snapshot.getRevision())
                .setCopyMode(StateCopyMode.STATE_COPY_MODE_ANSWER)
                .build();
        localController.receive("pulse", pulse);
        return localController;
    }

    // The config classes have no equals, so they are compared as JSON.
    private static List<Object> describe(ServerBase serverBase) {
        if (serverBase == null) {
            return null;
        }
        List<Object> values = Arrays.asList(
                serverBase.getName(), serverBase.getMinMemory(), serverBase.getMaxMemory(), serverBase.getMaxPlayers(),
                JSON.serialize(serverBase.getSource()), JSON.serialize(serverBase.getWorkflows()), serverBase.getProperties(),
                serverBase.getTags(), serverBase.getType(), serverBase.getCreatedAt(), serverBase.getUpdatedAt());
        if (serverBase instanceof Group group) {
            return concat(values, Arrays.asList(group.getServerGroupId(), JSON.serialize(group.getDeployment()), group.isActive(),
                    group.getPriority(), JSON.serialize(group.getScaling())));
        }
        PersistentServer persistentServer = (PersistentServer) serverBase;
        return concat(values, Arrays.asList(persistentServer.getPersistentServerId(), persistentServer.isActive(),
                persistentServer.getPriority(), persistentServer.getPlayerCount(), persistentServer.getServerhostId()));
    }

    private static List<Object> concat(List<Object> first, List<Object> second) {
        List<Object> values = new ArrayList<>(first);
        values.addAll(second);
        return values;
    }

    private static CloudApiOptions buildOptions(LocalControllerWithCopy localController) {
        return CloudApiOptions.builder()
                .controllerUrl(localController.getControllerUrl())
                .networkId(NETWORK_ID)
                .networkSecret("network-password")
                .disableCache()
                .build();
    }
}
