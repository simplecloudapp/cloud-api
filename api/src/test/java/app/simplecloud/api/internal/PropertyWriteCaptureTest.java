package app.simplecloud.api.internal;

import app.simplecloud.api.CloudApiOptions;
import app.simplecloud.api.cache.QueryCache;
import app.simplecloud.api.internal.blueprint.InlineBlueprintLifecycle;
import app.simplecloud.api.internal.cache.NoOpQueryCache;
import app.simplecloud.api.internal.group.GroupApiImpl;
import app.simplecloud.api.internal.persistentserver.PersistentServerApiImpl;
import app.simplecloud.api.internal.player.PlayerApiImpl;
import app.simplecloud.api.internal.server.ServerApiImpl;
import app.simplecloud.api.internal.web.ApiClients;
import app.simplecloud.api.web.ApiClient;
import app.simplecloud.api.web.apis.BlueprintsApi;
import okhttp3.mockwebserver.Dispatcher;
import okhttp3.mockwebserver.MockResponse;
import okhttp3.mockwebserver.MockWebServer;
import okhttp3.mockwebserver.RecordedRequest;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import java.util.AbstractMap;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.ConcurrentModificationException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * Covers what the property writes and deletes send when the caller changes its map or list between
 * the call and the request, which waits here until the test runs it.
 */
class PropertyWriteCaptureTest {

    private static final UUID PLAYER_ID = UUID.fromString("11111111-1111-1111-1111-111111111111");
    private static final String ID = "6f1c2d3e-4a5b-4c6d-8e7f-901234567890";

    private final Queue<Runnable> waiting = new ArrayDeque<>();
    private MockWebServer controller;

    @BeforeEach
    void startController() throws Exception {
        controller = new MockWebServer();
        controller.setDispatcher(new Dispatcher() {
            @Override
            public MockResponse dispatch(RecordedRequest request) {
                return new MockResponse().setHeader("Content-Type", "application/json").setBody("{}");
            }
        });
        controller.start();
    }

    @AfterEach
    void stopController() throws Exception {
        controller.close();
    }

    /** The four APIs of one client, all waiting on the same queue. */
    private record Apis(PlayerApiImpl player, GroupApiImpl group, ServerApiImpl server,
                        PersistentServerApiImpl persistentServer) {
    }

    private Apis apis() {
        CloudApiOptions options = CloudApiOptions.builder()
                .controllerUrl(controller.url("/").toString())
                .networkId("network")
                .networkSecret("secret")
                .build();
        ApiClient http = ApiClients.create(options);
        InlineBlueprintLifecycle blueprints = new InlineBlueprintLifecycle(options, new BlueprintsApi(http));
        QueryCache cache = new NoOpQueryCache();
        return new Apis(
                new PlayerApiImpl(options, null, http, waiting::add),
                new GroupApiImpl(options, cache, http, blueprints, waiting::add),
                new ServerApiImpl(options, cache, http, waiting::add),
                new PersistentServerApiImpl(options, cache, http, blueprints, waiting::add)
        );
    }

    private String nextRequestBody() throws InterruptedException {
        return controller.takeRequest().getBody().readUtf8();
    }

    @FunctionalInterface
    private interface PropertyWrite {
        CompletableFuture<?> send(Apis apis, Map<String, ?> properties);
    }

    @FunctionalInterface
    private interface PropertyDelete {
        CompletableFuture<?> send(Apis apis, List<String> keys);
    }

    // The test maps hold only strings, so they fit both the players' and the other APIs' value type.
    @SuppressWarnings("unchecked")
    static Stream<Arguments> writes() {
        return Stream.of(
                write("set player properties",
                        (apis, map) -> apis.player().setPlayerProperties(PLAYER_ID, (Map<String, String>) map)),
                write("update player properties",
                        (apis, map) -> apis.player().updatePlayerProperties(PLAYER_ID, (Map<String, String>) map)),
                write("update group properties",
                        (apis, map) -> apis.group().updateGroupProperties(ID, (Map<String, Object>) map)),
                write("update server properties",
                        (apis, map) -> apis.server().updateServerProperties(ID, (Map<String, Object>) map)),
                write("update persistent server properties",
                        (apis, map) -> apis.persistentServer().updatePersistentServerProperties(ID, (Map<String, Object>) map))
        );
    }

    static Stream<Arguments> deletes() {
        return Stream.of(
                delete("delete player properties", (apis, keys) -> apis.player().deletePlayerProperties(PLAYER_ID, keys)),
                delete("delete group properties", (apis, keys) -> apis.group().deleteGroupProperties(ID, keys)),
                delete("delete server properties", (apis, keys) -> apis.server().deleteServerProperties(ID, keys)),
                delete("delete persistent server properties",
                        (apis, keys) -> apis.persistentServer().deletePersistentServerProperties(ID, keys))
        );
    }

    private static Arguments write(String name, PropertyWrite write) {
        return Arguments.of(name, write);
    }

    private static Arguments delete(String name, PropertyDelete delete) {
        return Arguments.of(name, delete);
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("writes")
    void write_sendsTheMapAsItWasWhenCalled(String name, PropertyWrite write) throws Exception {
        Map<String, String> properties = new LinkedHashMap<>();
        properties.put("z", "first");
        properties.put("a", null);
        properties.put("m", "last");

        CompletableFuture<?> written = write.send(apis(), properties);
        properties.clear();
        properties.put("later", "change");
        waiting.remove().run();
        written.join();

        // The HTTP client leaves null values out.
        assertEquals("{\"properties\":{\"z\":\"first\",\"m\":\"last\"}}", nextRequestBody());
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("deletes")
    void delete_sendsTheKeysAsTheyWereWhenCalled(String name, PropertyDelete delete) throws Exception {
        List<String> keys = new ArrayList<>(Arrays.asList("z", null, "a"));

        CompletableFuture<?> deleted = delete.send(apis(), keys);
        keys.clear();
        keys.add("later");
        waiting.remove().run();
        deleted.join();

        assertEquals("{\"keys\":[\"z\",null,\"a\"]}", nextRequestBody());
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("writes")
    void write_acceptsNoMap(String name, PropertyWrite write) throws Exception {
        CompletableFuture<?> written = write.send(apis(), null);
        waiting.remove().run();
        written.join();

        assertEquals("{}", nextRequestBody());
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("deletes")
    void delete_acceptsNoList(String name, PropertyDelete delete) throws Exception {
        CompletableFuture<?> deleted = delete.send(apis(), null);
        waiting.remove().run();
        deleted.join();

        assertEquals("{}", nextRequestBody());
    }

    /** A map another thread is changing can fail while it is read. That has always failed the future. */
    @ParameterizedTest(name = "{0}")
    @MethodSource("writes")
    void write_mapThatCannotBeRead_failsTheFutureInsteadOfTheCall(String name, PropertyWrite write) {
        ConcurrentModificationException unreadable = new ConcurrentModificationException();
        Map<String, String> properties = new AbstractMap<>() {
            @Override
            public Set<Entry<String, String>> entrySet() {
                throw unreadable;
            }
        };

        CompletableFuture<?> written = write.send(apis(), properties);
        assertFalse(written.isDone());
        waiting.remove().run();

        CompletionException failure = assertThrows(CompletionException.class, written::join);
        assertSame(unreadable, failure.getCause());
        assertEquals(0, controller.getRequestCount());
    }

    /** The documented limit: only the map itself is copied, not the values in it. */
    @Test
    void write_sendsLaterChangesInsideANestedValue() throws Exception {
        List<String> nested = new ArrayList<>(List.of("before"));

        CompletableFuture<?> written = apis().group().updateGroupProperties(ID, Map.of("nested", nested));
        nested.add("after");
        waiting.remove().run();
        written.join();

        assertEquals("{\"properties\":{\"nested\":[\"before\",\"after\"]}}", nextRequestBody());
    }
}
