package app.simplecloud.api.internal.persistentserver;

import app.simplecloud.api.CloudApiException;
import app.simplecloud.api.cache.CacheConfig;
import app.simplecloud.api.cache.QueryKey;
import app.simplecloud.api.internal.FakeController;
import app.simplecloud.api.internal.cache.QueryCacheImpl;
import app.simplecloud.api.internal.web.ApiClients;
import app.simplecloud.api.persistentserver.PersistentServer;
import app.simplecloud.api.persistentserver.UpdatePersistentServerRequest;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayDeque;
import java.util.List;
import java.util.Queue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Covers updating a persistent server, which patches it and then reads it back. */
class PersistentServerUpdateTest {

    private static final String ID = "6f1c2d3e-4a5b-4c6d-8e7f-901234567890";
    private static final QueryKey KEY = QueryKey.of("persistentServer", ID);
    private static final String PATCH = "PATCH /v0/persistent-servers?persistent_server_id=" + ID;
    private static final String READ_BACK = "GET /v0/persistent-servers?persistent_server_id=" + ID;

    private final QueryCacheImpl cache = new QueryCacheImpl(CacheConfig.DEFAULT);
    private final ExecutorService singleThread = Executors.newSingleThreadExecutor();
    private FakeController controller;
    private PersistentServerApiImpl api;

    @BeforeEach
    void startController() throws Exception {
        controller = new FakeController();
        api = new PersistentServerApiImpl(
                controller.options(), cache, ApiClients.create(controller.options()), singleThread);
        cache.set(KEY, "outdated");
    }

    @AfterEach
    void stopController() {
        controller.close();
        singleThread.shutdownNow();
        cache.shutdown();
    }

    private CompletableFuture<PersistentServer> update() {
        UpdatePersistentServerRequest request = UpdatePersistentServerRequest.builder().active(true).build();
        return api.updatePersistentServer(ID, request);
    }

    /**
     * Regression test: the update used to block its own thread until the read back finished, which
     * an executor with one free thread could never run.
     */
    @Test
    void update_readsTheServerBackWithoutHoldingAnExecutorThread() throws Exception {
        controller.answer("GET /v0/persistent-servers", 200,
                "{\"persistent_servers\":[{\"persistent_server_id\":\"" + ID + "\",\"name\":\"Lobby\"}]}");

        PersistentServer updated = update().get(5, TimeUnit.SECONDS);

        assertEquals("Lobby", updated.getName());
        assertEquals(List.of(PATCH, READ_BACK), controller.requests());
    }

    /** Regression test: cancelling stopped the read back, but the patch was still sent. */
    @Test
    void cancelledBeforeItStarts_sendsNothing() {
        Queue<Runnable> waiting = new ArrayDeque<>();
        PersistentServerApiImpl waitingApi = new PersistentServerApiImpl(
                controller.options(), cache, ApiClients.create(controller.options()), waiting::add);

        CompletableFuture<PersistentServer> update = waitingApi.updatePersistentServer(
                ID, UpdatePersistentServerRequest.builder().active(true).build());
        update.cancel(false);
        assertEquals(1, waiting.size());
        waiting.remove().run();

        assertTrue(waiting.isEmpty(), "a cancelled update must not queue more work");
        assertEquals(List.of(), controller.requests());
        assertEquals("outdated", cache.get(KEY).getData());
    }

    @Test
    void failedReadBack_reachesTheCallerAfterThePatchWasApplied() {
        controller.answer("GET /v0/persistent-servers", 503, "{\"error\":\"restarting\"}");

        CompletionException failure = assertThrows(CompletionException.class,
                () -> update().orTimeout(5, TimeUnit.SECONDS).join());

        CloudApiException cause = assertInstanceOf(CloudApiException.class, failure.getCause());
        assertEquals(CloudApiException.Reason.UNAVAILABLE, cause.getReason());
        assertEquals(List.of(PATCH, READ_BACK), controller.requests());
        assertNull(cache.get(KEY), "the outdated server must not stay cached");
    }

    @Test
    void failedPatch_keepsTheCacheAndReadsNothingBack() {
        controller.answer("PATCH /v0/persistent-servers", 409, "{\"error\":\"name taken\"}");

        CompletionException failure = assertThrows(CompletionException.class,
                () -> update().orTimeout(5, TimeUnit.SECONDS).join());

        CloudApiException cause = assertInstanceOf(CloudApiException.class, failure.getCause());
        assertEquals(CloudApiException.Reason.CONFLICT, cause.getReason());
        assertEquals(List.of(PATCH), controller.requests());
        assertEquals("outdated", cache.get(KEY).getData());
    }
}
