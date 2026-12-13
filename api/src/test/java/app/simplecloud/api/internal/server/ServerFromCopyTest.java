package app.simplecloud.api.internal.server;

import app.simplecloud.api.CloudApiOptions;
import app.simplecloud.api.group.Group;
import app.simplecloud.api.internal.cache.NoOpQueryCache;
import app.simplecloud.api.internal.group.GroupApiImpl;
import app.simplecloud.api.internal.networkcopy.LocalControllerWithCopy;
import app.simplecloud.api.internal.persistentserver.PersistentServerApiImpl;
import app.simplecloud.api.internal.web.ApiClients;
import app.simplecloud.api.persistentserver.PersistentServer;
import app.simplecloud.api.server.Server;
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
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static app.simplecloud.api.internal.networkcopy.StateMessages.buildStatePersistentServer;
import static app.simplecloud.api.internal.networkcopy.StateMessages.buildStateServerGroup;
import static app.simplecloud.api.internal.networkcopy.StateMessages.toUuidBytes;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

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
                assertSame(groupsById.get(server.getServerGroupId()), server.getGroup(), server.getServerId());
                assertSame(persistentServersById.get(server.getPersistentServerId()), server.getPersistentServer(), server.getServerId());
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
    void sharedObjectsHaveReadOnlyCollectionsAndSeparateConfigs() throws IOException, InterruptedException {
        try (LocalControllerWithCopy localController = startAnswering(buildSnapshot())) {
            CloudApiOptions options = buildOptions(localController);
            ServerApiImpl serverApi = new ServerApiImpl(options, new NoOpQueryCache(), ApiClients.create(options), Runnable::run, localController.getSynchronizer());

            Server server = serverApi.getAllServers().join().getFirst();
            assertSame(server, serverApi.getServerById(server.getServerId()).join());
            Group group = server.getGroup();
            assertThrows(UnsupportedOperationException.class, () -> group.getTags().add("other"));
            assertThrows(UnsupportedOperationException.class, () -> group.getProperties().clear());
            Map<?, ?> limits = (Map<?, ?>) group.getProperties().get("limits");
            List<?> slots = (List<?>) limits.get("slots");
            assertNull(slots.get(1));
            assertThrows(UnsupportedOperationException.class, limits::clear);
            assertThrows(UnsupportedOperationException.class, slots::clear);

            group.getScaling().getScaleDown().setIdleTime("1h");
            group.getDeployment().getHosts()[0].setName("other");
            group.getSource().setImage("other");
            group.getWorkflows().getWhen().getStart().clear();
            assertEquals("5m", group.getScaling().getScaleDown().getIdleTime());
            assertEquals("host", group.getDeployment().getHosts()[0].getName());
            assertNull(group.getSource().getImage());
            assertEquals(List.of("boot"), group.getWorkflows().getWhen().getStart());

            PersistentServer persistent = serverApi.getAllServers().join().getLast().getPersistentServer();
            assertThrows(UnsupportedOperationException.class, () -> persistent.getTags().clear());
            assertThrows(UnsupportedOperationException.class, () -> persistent.getProperties().clear());
            persistent.getWorkflows().getManual().clear();
            assertEquals(List.of("reset"), persistent.getWorkflows().getManual());
        }
    }

    private static NetworkState buildSnapshot() {
        StateServerGroup lobbyGroup = buildStateServerGroup(LOBBY_GROUP_ID, "lobby", "2026-11-17T09:00:00Z").toBuilder()
                .setMinMemory(512)
                .setMaxMemory(1024)
                .setPriority(2)
                .setActive(true)
                .addTags("hub")
                .setPropertiesJson(ByteString.copyFromUtf8("{\"limits\":{\"slots\":[2,null]}}"))
                .setDeploymentJson(ByteString.copyFromUtf8("{\"hosts\":[{\"name\":\"host\"}]}"))
                .setWorkflowsJson(ByteString.copyFromUtf8("{\"when\":{\"start\":[\"boot\"]}}"))
                .setScalingJson(ByteString.copyFromUtf8(SCALING_JSON))
                .build();
        StatePersistentServer persistentServer = buildStatePersistentServer(PERSISTENT_SERVER_ID, "survival", "2026-11-17T09:00:00Z").toBuilder()
                .setMinMemory(1024)
                .setPriority(7)
                .setWorkflowsJson(ByteString.copyFromUtf8("{\"manual\":[\"reset\"]}"))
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

    private static CloudApiOptions buildOptions(LocalControllerWithCopy localController) {
        return CloudApiOptions.builder()
                .controllerUrl(localController.getControllerUrl())
                .networkId(NETWORK_ID)
                .networkSecret("network-password")
                .disableCache()
                .build();
    }
}
