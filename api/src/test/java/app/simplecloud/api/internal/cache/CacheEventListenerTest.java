package app.simplecloud.api.internal.cache;

import app.simplecloud.api.cache.QueryKey;
import app.simplecloud.api.event.EventApi;
import app.simplecloud.api.event.Subscription;
import app.simplecloud.api.event.blueprint.BlueprintEventApi;
import app.simplecloud.api.event.group.GroupEventApi;
import app.simplecloud.api.event.persistentserver.PersistentServerEventApi;
import app.simplecloud.api.event.player.PlayerEventApi;
import app.simplecloud.api.event.server.ServerEventApi;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import java.lang.reflect.Method;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.Proxy;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CacheEventListenerTest {

    private static final long LONG_WINDOW_MS = 60_000;
    private static final long SHORT_WINDOW_MS = 50;

    private static final Set<QueryKey> SERVER_LIST_PATTERNS = Set.of(
            QueryKey.of("servers"),
            QueryKey.of("server", "numerical")
    );
    private static final Set<QueryKey> GROUP_LIST_PATTERNS = Set.of(
            QueryKey.of("groups"),
            QueryKey.of("group", "name")
    );
    private static final Set<QueryKey> PERSISTENT_SERVER_LIST_PATTERNS = Set.of(
            QueryKey.of("persistentServers"),
            QueryKey.of("persistentServer", "name")
    );
    /** Servers embed their group or persistent server, so an edit of either outdates every server entry. */
    private static final Set<QueryKey> ALL_SERVER_PATTERNS = Set.of(
            QueryKey.of("servers"),
            QueryKey.of("server")
    );

    /**
     * Fired events answer every getter with the getter's own name, so the expected key names the
     * getter the listener must read the ID from.
     */
    static Stream<Arguments> eventsAndTheirInvalidations() {
        Set<QueryKey> serverKey = Set.of(QueryKey.of("server", "getServerId"));
        Set<QueryKey> groupKey = Set.of(QueryKey.of("group", "getServerGroupId"));
        Set<QueryKey> persistentServerKey = Set.of(QueryKey.of("persistentServer", "getPersistentServerId"));
        return Stream.of(
                Arguments.of("server.onStarted", serverKey, SERVER_LIST_PATTERNS),
                Arguments.of("server.onStopped", serverKey, SERVER_LIST_PATTERNS),
                Arguments.of("server.onStateChanged", serverKey, SERVER_LIST_PATTERNS),
                Arguments.of("server.onDeleted", serverKey, SERVER_LIST_PATTERNS),
                Arguments.of("server.onUpdated", serverKey, SERVER_LIST_PATTERNS),
                Arguments.of("group.onCreated", groupKey, GROUP_LIST_PATTERNS),
                Arguments.of("group.onUpdated", groupKey, union(GROUP_LIST_PATTERNS, ALL_SERVER_PATTERNS)),
                Arguments.of("group.onDeleted", groupKey, GROUP_LIST_PATTERNS),
                Arguments.of("persistentServer.onCreated", persistentServerKey, PERSISTENT_SERVER_LIST_PATTERNS),
                Arguments.of("persistentServer.onStarted", persistentServerKey, PERSISTENT_SERVER_LIST_PATTERNS),
                Arguments.of("persistentServer.onStopped", persistentServerKey, PERSISTENT_SERVER_LIST_PATTERNS),
                Arguments.of("persistentServer.onUpdated", persistentServerKey,
                        union(PERSISTENT_SERVER_LIST_PATTERNS, ALL_SERVER_PATTERNS)),
                Arguments.of("persistentServer.onDeleted", persistentServerKey, PERSISTENT_SERVER_LIST_PATTERNS)
        );
    }

    private static Set<QueryKey> union(Set<QueryKey> first, Set<QueryKey> second) {
        return Stream.concat(first.stream(), second.stream()).collect(Collectors.toSet());
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("eventsAndTheirInvalidations")
    void event_invalidatesItsEntityAndLists(String handler, Set<QueryKey> expectedKeys, Set<QueryKey> expectedPatterns) {
        RecordingCache cache = new RecordingCache();
        FakeEventApi eventApi = new FakeEventApi();
        CacheEventListener listener = new CacheEventListener(cache, LONG_WINDOW_MS);
        listener.subscribeTo(eventApi);

        eventApi.fire(handler);
        listener.shutdown();

        assertEquals(expectedKeys, Set.copyOf(cache.invalidations));
        assertEquals(expectedPatterns, Set.copyOf(cache.patternInvalidations));
    }

    @Test
    void subscribesToEveryCacheRelevantEvent() {
        FakeEventApi eventApi = new FakeEventApi();

        CacheEventListener listener = new CacheEventListener(new RecordingCache(), LONG_WINDOW_MS);
        listener.subscribeTo(eventApi);

        Set<String> expectedHandlers = eventsAndTheirInvalidations()
                .map(arguments -> (String) arguments.get()[0])
                .collect(Collectors.toSet());
        assertEquals(expectedHandlers, eventApi.handlers.keySet());
        listener.shutdown();
    }

    @Test
    void eventsInsideOneWindow_areAppliedOnce() {
        RecordingCache cache = new RecordingCache();
        FakeEventApi eventApi = new FakeEventApi();
        CacheEventListener listener = new CacheEventListener(cache, LONG_WINDOW_MS);
        listener.subscribeTo(eventApi);

        eventApi.fire("server.onUpdated");
        eventApi.fire("server.onUpdated");
        eventApi.fire("server.onUpdated");
        listener.shutdown();

        assertEquals(List.of(QueryKey.of("server", "getServerId")), cache.invalidations);
        assertEquals(SERVER_LIST_PATTERNS.size(), cache.patternInvalidations.size());
    }

    /**
     * Regression test: each event used to cancel and restart the timer, so events arriving
     * faster than the window kept the cache from ever being invalidated.
     */
    @Test
    void steadyEventStream_stillInvalidatesWhileEventsKeepArriving() throws Exception {
        RecordingCache cache = new RecordingCache();
        FakeEventApi eventApi = new FakeEventApi();
        // A window far above the event interval: the old timer restart only escapes this test if
        // one sleep overshoots by the whole window.
        long batchWindowMs = 300;
        long eventIntervalMs = 10;
        CacheEventListener listener = new CacheEventListener(cache, batchWindowMs);
        listener.subscribeTo(eventApi);

        long giveUpAfterMs = 5_000;
        long giveUpAt = System.currentTimeMillis() + giveUpAfterMs;
        while (cache.invalidations.isEmpty() && System.currentTimeMillis() < giveUpAt) {
            eventApi.fire("server.onUpdated");
            Thread.sleep(eventIntervalMs);
        }
        boolean invalidatedDuringStream = !cache.invalidations.isEmpty();
        listener.shutdown();

        assertTrue(invalidatedDuringStream, "the cache must be invalidated while events keep arriving");
    }

    @Test
    void shutdown_flushesInvalidationsQueuedBeforeShutdown() {
        RecordingCache cache = new RecordingCache();
        FakeEventApi eventApi = new FakeEventApi();
        CacheEventListener listener = new CacheEventListener(cache, LONG_WINDOW_MS);
        listener.subscribeTo(eventApi);

        eventApi.fire("server.onUpdated");
        listener.shutdown();

        assertTrue(cache.invalidations.contains(QueryKey.of("server", "getServerId")));
        assertTrue(cache.patternInvalidations.contains(QueryKey.of("servers")));
    }

    @Test
    void shutdown_ignoresEventCallbackAlreadyQueuedByDispatcher() {
        RecordingCache cache = new RecordingCache();
        FakeEventApi eventApi = new FakeEventApi();
        CacheEventListener listener = new CacheEventListener(cache, SHORT_WINDOW_MS);
        listener.subscribeTo(eventApi);

        listener.shutdown();
        eventApi.fire("server.onUpdated");

        assertTrue(cache.invalidations.isEmpty());
        assertTrue(cache.patternInvalidations.isEmpty());
    }

    @Test
    void shutdownFlushesPendingChangesEvenIfUnsubscribingFails() {
        RecordingCache cache = new RecordingCache();
        FakeEventApi events = new FakeEventApi();
        CacheEventListener listener = new CacheEventListener(cache, LONG_WINDOW_MS);
        listener.subscribeTo(events);
        events.fire("server.onUpdated");
        events.failOnClose = true;

        assertThrows(IllegalStateException.class, listener::shutdown);

        assertEquals(List.of(QueryKey.of("server", "getServerId")), cache.invalidations);
    }

    @Test
    void shutdown_closesEverySubscription() {
        FakeEventApi eventApi = new FakeEventApi();
        CacheEventListener listener = new CacheEventListener(new RecordingCache(), LONG_WINDOW_MS);
        listener.subscribeTo(eventApi);

        listener.shutdown();

        assertEquals(eventApi.handlers.size(), eventApi.closedSubscriptions.get());
    }

    @Test
    void shutdown_calledTwice_closesSubscriptionsOnce() {
        FakeEventApi eventApi = new FakeEventApi();
        CacheEventListener listener = new CacheEventListener(new RecordingCache(), LONG_WINDOW_MS);
        listener.subscribeTo(eventApi);

        listener.shutdown();
        listener.shutdown();

        assertEquals(eventApi.handlers.size(), eventApi.closedSubscriptions.get());
    }

    private static final class RecordingCache extends NoOpQueryCache {
        private final List<QueryKey> invalidations = new CopyOnWriteArrayList<>();
        private final List<QueryKey> patternInvalidations = new CopyOnWriteArrayList<>();

        @Override
        public void invalidate(QueryKey key) {
            invalidations.add(key);
        }

        @Override
        public void invalidateAll(QueryKey keyPattern) {
            patternInvalidations.add(keyPattern);
        }
    }

    /**
     * Records every handler the listener registers under "entity.method", and fires them with an
     * event whose getters return their own method name.
     */
    private static final class FakeEventApi implements EventApi {
        private final Map<String, Consumer<Object>> handlers = new ConcurrentHashMap<>();
        private boolean failOnClose;
        private final AtomicInteger closedSubscriptions = new AtomicInteger();
        private final ServerEventApi server = recordingProxy(ServerEventApi.class, "server");
        private final GroupEventApi group = recordingProxy(GroupEventApi.class, "group");
        private final PersistentServerEventApi persistentServer =
                recordingProxy(PersistentServerEventApi.class, "persistentServer");

        void fire(String handlerName) {
            Consumer<Object> handler = handlers.get(handlerName);
            Object event = eventAnsweringGetterNames(handlerName);
            handler.accept(event);
        }

        private Object eventAnsweringGetterNames(String handlerName) {
            Method registration = registrationMethod(handlerName);
            ParameterizedType consumerType = (ParameterizedType) registration.getGenericParameterTypes()[0];
            Class<?> eventType = (Class<?>) consumerType.getActualTypeArguments()[0];
            return Proxy.newProxyInstance(
                    eventType.getClassLoader(),
                    new Class<?>[]{eventType},
                    (proxy, method, args) -> method.getName()
            );
        }

        private Method registrationMethod(String handlerName) {
            String[] parts = handlerName.split("\\.");
            Class<?> apiType = switch (parts[0]) {
                case "server" -> ServerEventApi.class;
                case "group" -> GroupEventApi.class;
                case "persistentServer" -> PersistentServerEventApi.class;
                default -> throw new IllegalArgumentException(handlerName);
            };
            for (Method method : apiType.getMethods()) {
                if (method.getName().equals(parts[1])) {
                    return method;
                }
            }
            throw new IllegalArgumentException(handlerName);
        }

        @SuppressWarnings("unchecked")
        private <T> T recordingProxy(Class<T> apiType, String entity) {
            Subscription subscription = () -> {
                if (failOnClose) {
                    throw new IllegalStateException("Cannot unsubscribe");
                }
                closedSubscriptions.incrementAndGet();
            };
            return (T) Proxy.newProxyInstance(
                    apiType.getClassLoader(),
                    new Class<?>[]{apiType},
                    (proxy, method, args) -> {
                        handlers.put(entity + "." + method.getName(), (Consumer<Object>) args[0]);
                        return subscription;
                    }
            );
        }

        @Override
        public ServerEventApi server() {
            return server;
        }

        @Override
        public GroupEventApi group() {
            return group;
        }

        @Override
        public PersistentServerEventApi persistentServer() {
            return persistentServer;
        }

        @Override
        public BlueprintEventApi blueprint() {
            return null;
        }

        @Override
        public PlayerEventApi player() {
            return null;
        }
    }
}
