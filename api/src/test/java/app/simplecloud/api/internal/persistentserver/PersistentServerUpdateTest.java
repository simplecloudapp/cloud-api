package app.simplecloud.api.internal.persistentserver;

import app.simplecloud.api.CloudApiException;
import app.simplecloud.api.CloudApiOptions;
import app.simplecloud.api.cache.CacheConfig;
import app.simplecloud.api.cache.QueryKey;
import app.simplecloud.api.group.GroupServerType;
import app.simplecloud.api.internal.FakeController;
import app.simplecloud.api.internal.blueprint.BlueprintWriter;
import app.simplecloud.api.internal.cache.QueryCacheImpl;
import app.simplecloud.api.internal.networkcopy.NetworkCopies;
import app.simplecloud.api.internal.web.ApiClients;
import app.simplecloud.api.persistentserver.PersistentServer;
import app.simplecloud.api.persistentserver.UpdatePersistentServerRequest;
import app.simplecloud.api.web.ApiClient;
import app.simplecloud.api.web.apis.BlueprintsApi;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayDeque;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.Executor;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

/** Covers updating a persistent server, which returns and caches the server from the update's answer. */
class PersistentServerUpdateTest {

    private static final String ID = "6f1c2d3e-4a5b-4c6d-8e7f-901234567890";
    private static final QueryKey KEY = QueryKey.of("persistentServer", ID);
    private static final String PATCH = "PATCH /v0/persistent-servers?persistent_server_id=" + ID;

    private final QueryCacheImpl cache = new QueryCacheImpl(CacheConfig.DEFAULT);
    private final ExecutorService singleThread = Executors.newSingleThreadExecutor();
    private FakeController controller;
    private PersistentServerApiImpl api;

    @BeforeEach
    void startController() throws Exception {
        controller = new FakeController();
        api = apiOn(singleThread);
        cache.set(KEY, "outdated");
    }

    @AfterEach
    void stopController() {
        controller.close();
        singleThread.shutdownNow();
        cache.close();
    }

    private PersistentServerApiImpl apiOn(Executor executor) {
        CloudApiOptions options = controller.options();
        ApiClient http = ApiClients.create(options);
        BlueprintWriter blueprintWriter = new BlueprintWriter(options, new BlueprintsApi(http));
        return new PersistentServerApiImpl(options, cache, NetworkCopies.createEmpty(), http, blueprintWriter, executor);
    }

    private CompletableFuture<PersistentServer> update() {
        UpdatePersistentServerRequest request = UpdatePersistentServerRequest.builder().active(true).build();
        return api.updatePersistentServer(ID, request);
    }

    @Test
    void update_returnsAndCachesTheServerFromTheAnswer() throws Exception {
        controller.answer("PATCH /v0/persistent-servers", 200, """
                {"persistent_server_id": "%s", "name": "Lobby", "type": "SERVER", "min_memory": 512,
                 "max_memory": 1024, "max_players": 50, "player_count": 7, "active": true, "priority": 3,
                 "serverhost_id": "host-1", "source": {"type": "blueprint", "blueprint": "blueprint-1"},
                 "workflows": {"manual": ["restart"]}, "properties": {"color": "red"}, "tags": ["main"],
                 "created_at": "2026-01-01T00:00:00Z", "updated_at": "2026-01-02T00:00:00Z"}
                """.formatted(ID));

        PersistentServer updated = update().get(5, TimeUnit.SECONDS);

        assertEquals(ID, updated.getPersistentServerId());
        assertEquals("Lobby", updated.getName());
        assertEquals(GroupServerType.SERVER, updated.getType());
        assertEquals(512, updated.getMinMemory());
        assertEquals(1024, updated.getMaxMemory());
        assertEquals(50, updated.getMaxPlayers());
        assertEquals(7, updated.getPlayerCount());
        assertEquals(true, updated.isActive());
        assertEquals(3, updated.getPriority());
        assertEquals("host-1", updated.getServerhostId());
        assertEquals("blueprint-1", updated.getSource().getBlueprint());
        assertEquals(List.of("restart"), updated.getWorkflows().getManual());
        assertEquals(Map.of("color", "red"), updated.getProperties());
        assertEquals(List.of("main"), updated.getTags());
        assertEquals("2026-01-01T00:00:00Z", updated.getCreatedAt());
        assertEquals("2026-01-02T00:00:00Z", updated.getUpdatedAt());
        assertEquals(List.of(PATCH), controller.requests());
        assertSame(updated, cache.get(KEY).getData());
    }

    @Test
    void cancelledBeforeItStarts_sendsNothing() {
        Queue<Runnable> waiting = new ArrayDeque<>();
        PersistentServerApiImpl waitingApi = apiOn(waiting::add);

        CompletableFuture<PersistentServer> update = waitingApi.updatePersistentServer(
                ID, UpdatePersistentServerRequest.builder().active(true).build());
        update.cancel(false);
        waiting.remove().run();

        assertEquals(List.of(), controller.requests());
        assertEquals("outdated", cache.get(KEY).getData());
    }

    @Test
    void failedUpdate_keepsTheCache() {
        controller.answer("PATCH /v0/persistent-servers", 409, "{\"error\":\"name taken\"}");

        CompletionException failure = assertThrows(CompletionException.class,
                () -> update().orTimeout(5, TimeUnit.SECONDS).join());

        CloudApiException cause = assertInstanceOf(CloudApiException.class, failure.getCause());
        assertEquals(CloudApiException.Reason.CONFLICT, cause.getReason());
        assertEquals(List.of(PATCH), controller.requests());
        assertEquals("outdated", cache.get(KEY).getData());
    }
}
