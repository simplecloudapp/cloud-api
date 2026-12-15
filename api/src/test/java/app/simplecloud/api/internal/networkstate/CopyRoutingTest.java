package app.simplecloud.api.internal.networkstate;

import app.simplecloud.api.CloudApiOptions;
import app.simplecloud.api.group.GroupQuery;
import app.simplecloud.api.internal.cache.NoOpQueryCache;
import app.simplecloud.api.internal.group.GroupApiImpl;
import app.simplecloud.api.internal.persistentserver.PersistentServerApiImpl;
import app.simplecloud.api.internal.server.ServerApiImpl;
import app.simplecloud.api.internal.web.ApiClients;
import app.simplecloud.api.persistentserver.PersistentServerQuery;
import app.simplecloud.api.server.ServerQuery;
import app.simplecloud.api.server.ServerState;
import app.simplecloud.api.web.ApiClient;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.mockwebserver.Dispatcher;
import okhttp3.mockwebserver.MockResponse;
import okhttp3.mockwebserver.MockWebServer;
import okhttp3.mockwebserver.RecordedRequest;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.Optional;
import java.util.concurrent.Executor;

import static app.simplecloud.api.internal.networkstate.StateFixtures.HISTORY_ID;
import static app.simplecloud.api.internal.networkstate.StateFixtures.NETWORK_ID;
import static app.simplecloud.api.internal.networkstate.StateFixtures.group;
import static app.simplecloud.api.internal.networkstate.StateFixtures.persistentServer;
import static app.simplecloud.api.internal.networkstate.StateFixtures.server;
import static app.simplecloud.api.internal.networkstate.StateFixtures.snapshot;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Checks which reads the API answers from the copy and which it sends to the controller.
 */
class CopyRoutingTest {

    private static final String LOBBY_ID = "0b6e2c4a-7d1f-4e3b-9a5c-2f8d6e1b3c7a";
    private static final String LOBBY_1 = "11111111-1111-4111-8111-111111111111";
    private static final String SURVIVAL_ID = "5d0c1a2b-3c4d-4e5f-8a9b-0c1d2e3f4a5b";
    private static final String MISSING_ID = "99999999-9999-4999-8999-999999999999";
    private static final Executor DIRECT = Runnable::run;

    private final StateCopy copy = StateCopy.fromSnapshot(snapshot(9)
            .addServerGroups(group(LOBBY_ID, "Lobby"))
            .addPersistentServers(persistentServer(SURVIVAL_ID, "Survival"))
            .addServers(server(LOBBY_1, LOBBY_ID, 1))
            .build(), 0);
    private final NetworkStateReads copyReads = () -> Optional.of(new StateCopyReader(copy, NETWORK_ID));

    private MockWebServer controller;
    private CloudApiOptions options;
    private ApiClient apiClient;

    @BeforeEach
    void startController() throws IOException {
        controller = new MockWebServer();
        controller.setDispatcher(new Dispatcher() {
            @Override
            public @NotNull MockResponse dispatch(@NotNull RecordedRequest request) {
                return new MockResponse()
                        .setHeader("Content-Type", "application/json")
                        .setBody("{\"servers\":[],\"server_groups\":[],\"persistent_servers\":[]}");
            }
        });
        controller.start();
        options = CloudApiOptions.builder()
                .controllerUrl(controller.url("/").toString())
                .networkId(NETWORK_ID)
                .networkSecret("secret")
                .build();
        apiClient = ApiClients.create(options);
    }

    @AfterEach
    void stopController() throws IOException {
        controller.close();
    }

    @Test
    void serverReads_hitInCopy_sendNoRequest() {
        ServerApiImpl servers = new ServerApiImpl(options, new NoOpQueryCache(), apiClient, DIRECT, copyReads);

        assertTrue(servers.findServerById(LOBBY_1).join().isPresent());
        assertTrue(servers.findServerByNumericalId("Lobby", 1).join().isPresent());
        assertEquals(1, servers.getServersByGroup("Lobby").join().size());
        assertEquals(1, servers.getAllServers(ServerQuery.create()).join().size());
        assertEquals(0, controller.getRequestCount());
    }

    @Test
    void serverReads_missInCopy_askController() {
        ServerApiImpl servers = new ServerApiImpl(options, new NoOpQueryCache(), apiClient, DIRECT, copyReads);

        assertFalse(servers.findServerById(MISSING_ID).join().isPresent());
        assertTrue(controller.getRequestCount() > 0);
    }

    @Test
    void serverList_withUnknownState_asksController() {
        ServerApiImpl servers = new ServerApiImpl(options, new NoOpQueryCache(), apiClient, DIRECT, copyReads);

        servers.getAllServers(ServerQuery.create().filterByState(ServerState.UNKNOWN_STATE)).join();

        assertEquals(1, controller.getRequestCount());
    }

    @Test
    void groupReads_hitInCopy_sendNoRequest_andMissAsksController() {
        GroupApiImpl groups = new GroupApiImpl(options, new NoOpQueryCache(), apiClient, DIRECT, copyReads);

        assertTrue(groups.findGroupByName("Lobby").join().isPresent());
        assertTrue(groups.findGroupById(LOBBY_ID).join().isPresent());
        assertEquals(1, groups.getAllGroups(GroupQuery.create()).join().size());
        assertEquals(0, controller.getRequestCount());

        assertFalse(groups.findGroupByName("Missing").join().isPresent());
        assertTrue(controller.getRequestCount() > 0);
    }

    @Test
    void persistentServerReads_hitInCopy_sendNoRequest_andInvalidLimitAsksController() {
        PersistentServerApiImpl persistentServers =
                new PersistentServerApiImpl(options, new NoOpQueryCache(), apiClient, DIRECT, copyReads);

        assertTrue(persistentServers.findPersistentServerByName("Survival").join().isPresent());
        assertTrue(persistentServers.findPersistentServerById(SURVIVAL_ID).join().isPresent());
        assertEquals(0, controller.getRequestCount());

        persistentServers.getAllPersistentServers(PersistentServerQuery.create().limit(0)).join();
        assertEquals(1, controller.getRequestCount());
    }

    @Test
    void ownWrites_countOnlySuccessfulWrites_andTheirRevision() throws IOException {
        OwnWrites ownWrites = new OwnWrites();
        OkHttpClient client = new OkHttpClient.Builder().addInterceptor(ownWrites).build();
        controller.setDispatcher(new Dispatcher() {
            @Override
            public @NotNull MockResponse dispatch(@NotNull RecordedRequest request) {
                if ("/failed".equals(request.getPath())) {
                    return new MockResponse().setResponseCode(500);
                }
                return new MockResponse()
                        .setHeader("X-SC-State-History", Long.toString(HISTORY_ID))
                        .setHeader("X-SC-State-Revision", "12");
            }
        });

        send(client, new Request.Builder().url(controller.url("/read")).get().build());
        send(client, new Request.Builder().url(controller.url("/failed")).post(RequestBody.create(new byte[0])).build());
        assertEquals(0, ownWrites.countWrites());

        send(client, new Request.Builder().url(controller.url("/write")).post(RequestBody.create(new byte[0])).build());
        assertEquals(1, ownWrites.countWrites());
        assertFalse(ownWrites.areShownBy(copy));
        assertTrue(ownWrites.areShownBy(StateCopy.fromSnapshot(snapshot(12).build(), 0)));
    }

    private static void send(OkHttpClient client, Request request) throws IOException {
        client.newCall(request).execute().close();
    }
}
