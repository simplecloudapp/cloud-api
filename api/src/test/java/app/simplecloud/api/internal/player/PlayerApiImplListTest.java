package app.simplecloud.api.internal.player;

import app.simplecloud.api.CloudApiOptions;
import app.simplecloud.api.internal.web.ApiClients;
import app.simplecloud.api.player.CloudPlayer;
import app.simplecloud.api.player.PlayerQuery;
import okhttp3.HttpUrl;
import okhttp3.mockwebserver.MockResponse;
import okhttp3.mockwebserver.MockWebServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;

class PlayerApiImplListTest {

    private static final UUID PLAYER_ID = UUID.fromString("11111111-1111-1111-1111-111111111111");
    private static final UUID OTHER_PLAYER_ID = UUID.fromString("22222222-2222-2222-2222-222222222222");
    private static final Instant FIRST_SEEN_FROM = Instant.parse("2026-01-01T00:00:00Z");
    private static final Instant FIRST_SEEN_TO = Instant.parse("2026-01-02T00:00:00Z");
    private static final Instant LAST_SEEN_FROM = Instant.parse("2026-01-03T00:00:00Z");
    private static final Instant LAST_SEEN_TO = Instant.parse("2026-01-04T00:00:00Z");

    private final List<Runnable> queuedCalls = new ArrayList<>();
    private MockWebServer controller;

    @BeforeEach
    void startController() throws IOException {
        controller = new MockWebServer();
        controller.start();
        controller.enqueue(new MockResponse()
                .setHeader("Content-Type", "application/json")
                .setBody("{\"players\":[]}"));
    }

    @AfterEach
    void stopController() throws IOException {
        controller.close();
    }

    @Test
    void list_sendsTheFiltersTheQueryHadWhenListWasCalled() throws InterruptedException {
        PlayerQuery query = PlayerQuery.create()
                .filterByOnline(true)
                .filterByServer("lobby-1")
                .filterByProxy("proxy-1")
                .filterByPlayerId(PLAYER_ID)
                .filterByFirstSeen(FIRST_SEEN_FROM, FIRST_SEEN_TO)
                .filterByLastSeen(LAST_SEEN_FROM, LAST_SEEN_TO)
                .filterByOnlineTimeSeconds(10L, 20L)
                .search("Phil")
                .sortBy(PlayerQuery.SortField.NAME)
                .sortOrder(PlayerQuery.SortOrder.ASC)
                .limit(5)
                .offset(15);

        CompletableFuture<List<CloudPlayer>> players = playerApi().list(query);
        query.filterByOnline(false)
                .filterByServer("changed")
                .filterByProxy("changed")
                .filterByPlayerId(OTHER_PLAYER_ID)
                .filterByFirstSeen(null, null)
                .filterByLastSeen(null, null)
                .filterByOnlineTimeSeconds(null, null)
                .search("changed")
                .sortBy(PlayerQuery.SortField.LAST_SEEN)
                .sortOrder(PlayerQuery.SortOrder.DESC)
                .limit(6)
                .offset(16);
        runQueuedCalls();

        assertEquals(List.of(), players.join());
        HttpUrl url = controller.takeRequest().getRequestUrl();
        assertEquals("true", url.queryParameter("online"));
        assertEquals("lobby-1", url.queryParameter("server"));
        assertEquals("proxy-1", url.queryParameter("proxy"));
        assertEquals(List.of(PLAYER_ID.toString()), url.queryParameterValues("player_id"));
        assertEquals(FIRST_SEEN_FROM, instantParameter(url, "first_seen_from"));
        assertEquals(FIRST_SEEN_TO, instantParameter(url, "first_seen_to"));
        assertEquals(LAST_SEEN_FROM, instantParameter(url, "last_seen_from"));
        assertEquals(LAST_SEEN_TO, instantParameter(url, "last_seen_to"));
        assertEquals("10", url.queryParameter("online_time_seconds_min"));
        assertEquals("20", url.queryParameter("online_time_seconds_max"));
        assertEquals("Phil", url.queryParameter("search"));
        assertEquals("name", url.queryParameter("sort_by"));
        assertEquals("asc", url.queryParameter("sort_order"));
        assertEquals("5", url.queryParameter("limit"));
        assertEquals("15", url.queryParameter("offset"));
    }

    @Test
    void list_withoutFilters_sendsNoFilter() throws InterruptedException {
        PlayerApiImpl api = playerApi();

        api.list(PlayerQuery.create());
        runQueuedCalls();

        assertEquals(0, controller.takeRequest().getRequestUrl().querySize());
    }

    @Test
    void list_withOnlineTimeTheControllerCannotStore_failsTheFuture() {
        PlayerQuery query = PlayerQuery.create().filterByOnlineTimeSeconds(null, Integer.MAX_VALUE + 1L);

        CompletableFuture<List<CloudPlayer>> players = playerApi().list(query);

        assertFalse(players.isDone());
        runQueuedCalls();
        CompletionException error = assertThrows(CompletionException.class, players::join);
        assertInstanceOf(IllegalArgumentException.class, error.getCause());
        assertEquals(0, controller.getRequestCount());
    }

    private void runQueuedCalls() {
        queuedCalls.forEach(Runnable::run);
    }

    private PlayerApiImpl playerApi() {
        CloudApiOptions options = CloudApiOptions.builder()
                .controllerUrl(controller.url("/").toString())
                .networkId("network")
                .networkSecret("secret")
                .build();
        return new PlayerApiImpl(options, null, ApiClients.create(options), queuedCalls::add);
    }

    private static Instant instantParameter(HttpUrl url, String name) {
        return OffsetDateTime.parse(url.queryParameter(name)).toInstant();
    }
}
