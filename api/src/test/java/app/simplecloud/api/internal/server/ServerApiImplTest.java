package app.simplecloud.api.internal.server;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import app.simplecloud.api.CloudApiException;
import app.simplecloud.api.cache.CacheConfig;
import app.simplecloud.api.cache.QueryKey;
import app.simplecloud.api.internal.cache.QueryCacheImpl;
import app.simplecloud.api.server.Server;
import app.simplecloud.api.server.ServerQuery;
import app.simplecloud.api.server.ServerState;
import app.simplecloud.api.server.UpdateServerRequest;
import app.simplecloud.api.support.ControllerServer;
import app.simplecloud.api.support.TestContexts;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.Locale;
import java.util.concurrent.CompletionException;

class ServerApiImplTest {

    private static final String SERVER_ID = "7a1b2c3d-4e5f-4a6b-8c7d-9e0f1a2b3c4d";
    private static final String SERVERS = "/v0/servers";

    private final ControllerServer controller = ControllerServer.start();

    @AfterEach
    void stopController() {
        controller.close();
    }

    @Test
    void queryFiltersAreSentAsCommaSeparatedLists() {
        controller.on("GET", SERVERS, servers(server(1)));

        new ServerApiImpl(TestContexts.create(controller))
                .getAllServers(ServerQuery.create()
                        .filterByServerGroupName("lobby", "game")
                        .filterByState(ServerState.AVAILABLE, ServerState.INGAME)
                        .filterByTags("hub")
                        .limit(5)
                        .offset(10))
                .join();

        ControllerServer.Request request = controller.onlyRequest("GET", SERVERS);
        assertEquals("lobby,game", request.query("name"));
        assertEquals("AVAILABLE,INGAME", request.query("state"));
        assertEquals("hub", request.query("tags"));
        assertEquals("5", request.query("limit"));
        assertEquals("10", request.query("offset"));
    }

    @Test
    void findsServerByGroupAndNumericalId() {
        controller.on("GET", SERVERS, servers(server(1), server(2)));

        Server server = new ServerApiImpl(TestContexts.create(controller))
                .getServerByNumericalId("lobby", 2)
                .join();

        assertEquals(2, server.getNumericalId());
        ControllerServer.Request request = controller.onlyRequest("GET", SERVERS);
        assertEquals("lobby", request.query("name"));
        assertEquals("2", request.query("numerical_id"));
    }

    @Test
    void findsGroupServerByCloudName() {
        controller.on("GET", SERVERS, servers(server(1), server(2)));

        Server server = new ServerApiImpl(TestContexts.create(controller))
                .getServerByName("lobby-2")
                .join();

        assertEquals(2, server.getNumericalId());
        ControllerServer.Request request = controller.onlyRequest("GET", SERVERS);
        assertEquals("lobby", request.query("name"));
        assertEquals("2", request.query("numerical_id"));
    }

    @Test
    void findsPersistentServerByName() {
        controller.on("GET", SERVERS, servers(server(1), persistentServer(1)));

        Server server = new ServerApiImpl(TestContexts.create(controller))
                .getServerByName("lobby")
                .join();

        assertEquals("persistent-1", server.getPersistentServerId());
        assertEquals("lobby", controller.onlyRequest("GET", SERVERS).query("name"));
    }

    @Test
    void updatedServerIsServedFromTheCache() {
        QueryCacheImpl cache = new QueryCacheImpl(CacheConfig.DEFAULT);
        try {
            ServerApiImpl api = new ServerApiImpl(TestContexts.create(controller, cache));
            controller.on("PATCH", SERVERS, "{\"server\":" + server(1) + "}");

            api.updateServer(
                            SERVER_ID,
                            UpdateServerRequest.builder().maxPlayers(20).build())
                    .join();
            Server server = api.getServerById(SERVER_ID).join();

            assertEquals(SERVER_ID, server.getServerId());
            assertEquals(0, controller.requests("GET", SERVERS).size());
        } finally {
            cache.shutdown();
        }
    }

    @Test
    void serverCachedUnderAnUppercaseIdIsInvalidatedByTheLowercaseEventId() {
        QueryCacheImpl cache = new QueryCacheImpl(CacheConfig.DEFAULT);
        try {
            ServerApiImpl api = new ServerApiImpl(TestContexts.create(controller, cache));
            controller.on("GET", SERVERS, servers(server(1)));

            api.getServerById(SERVER_ID.toUpperCase(Locale.ROOT)).join();
            cache.invalidate(QueryKey.of("server", SERVER_ID));
            api.getServerById(SERVER_ID.toUpperCase(Locale.ROOT)).join();

            assertEquals(2, controller.requests("GET", SERVERS).size());
        } finally {
            cache.shutdown();
        }
    }

    @Test
    void unknownStateFilterIsRejectedWithoutAskingTheController() {
        CompletionException failure = assertThrows(
                CompletionException.class,
                () -> new ServerApiImpl(TestContexts.create(controller))
                        .getAllServers(ServerQuery.create().filterByState(ServerState.UNKNOWN_STATE))
                        .join());

        CloudApiException exception = assertInstanceOf(CloudApiException.class, failure.getCause());
        assertEquals(CloudApiException.Reason.INVALID_REQUEST, exception.getReason());
        assertEquals(0, controller.requests().size());
    }

    @Test
    void updateWithoutServerInResponseFails() {
        controller.on("PATCH", SERVERS, "{}");

        CompletionException failure = assertThrows(
                CompletionException.class,
                () -> new ServerApiImpl(TestContexts.create(controller))
                        .updateServer(
                                SERVER_ID,
                                UpdateServerRequest.builder().maxPlayers(20).build())
                        .join());

        CloudApiException exception = assertInstanceOf(CloudApiException.class, failure.getCause());
        assertEquals(CloudApiException.Reason.UNKNOWN, exception.getReason());
    }

    @Test
    void groupLookupIgnoresServersOfAPersistentServerWithTheSameName() {
        controller.on("GET", SERVERS, servers(persistentServer(1), server(1)));

        Server server = new ServerApiImpl(TestContexts.create(controller))
                .getServerByNumericalId("lobby", 1)
                .join();

        assertEquals("group-1", server.getServerGroupId());
    }

    @Test
    void wholeNumberPropertiesAreReadAsLongs() {
        String properties = ",\"properties\":{\"slots\":5,\"ratio\":0.5}";
        controller.on("GET", SERVERS, servers(server(1).replaceFirst("}$", properties + "}")));

        Server server = new ServerApiImpl(TestContexts.create(controller))
                .getServerByNumericalId("lobby", 1)
                .join();

        assertEquals(5L, server.getProperties().get("slots"));
        assertEquals(0.5, server.getProperties().get("ratio"));
    }

    @Test
    void serverWithoutRecentActivityHasNoLastActivity() {
        controller.on("GET", SERVERS, servers(server(1).replaceFirst("}$", ",\"last_activity\":\"\"}")));

        Server server = new ServerApiImpl(TestContexts.create(controller))
                .getServerByNumericalId("lobby", 1)
                .join();

        assertNull(server.lastActivity());
    }

    private static String servers(String... servers) {
        return "{\"servers\":[" + String.join(",", servers) + "]}";
    }

    private static String server(int numericalId) {
        return "{\"server_id\":\"" + SERVER_ID + "\",\"numerical_id\":" + numericalId + ",\"state\":\"AVAILABLE\""
                + ",\"server_group_id\":\"group-1\",\"server_group\":{\"id\":\"group-1\",\"name\":\"lobby\"}"
                + ",\"created_at\":\"2026-01-01T00:00:00Z\",\"updated_at\":\"2026-01-01T00:00:00Z\"}";
    }

    private static String persistentServer(int numericalId) {
        return "{\"server_id\":\"" + SERVER_ID + "\",\"numerical_id\":" + numericalId + ",\"state\":\"AVAILABLE\""
                + ",\"persistent_server_id\":\"persistent-1\""
                + ",\"persistent_server\":{\"id\":\"persistent-1\",\"name\":\"lobby\"}"
                + ",\"created_at\":\"2026-01-01T00:00:00Z\",\"updated_at\":\"2026-01-01T00:00:00Z\"}";
    }
}
