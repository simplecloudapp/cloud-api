package app.simplecloud.api.internal.persistentserver;

import app.simplecloud.api.cache.CacheConfig;
import app.simplecloud.api.cache.QueryCache;
import app.simplecloud.api.cache.QueryKey;
import app.simplecloud.api.internal.cache.PersistentServerCacheKeys;
import app.simplecloud.api.internal.cache.QueryCacheImpl;
import app.simplecloud.api.internal.networkcopy.NetworkCopies;
import app.simplecloud.api.persistentserver.PersistentServer;
import app.simplecloud.api.persistentserver.PersistentServerQuery;
import build.buf.gen.simplecloud.controller.v2.NetworkState;
import build.buf.gen.simplecloud.controller.v2.StateServer;
import build.buf.gen.simplecloud.controller.v2.StateServerMetrics;
import org.junit.jupiter.api.Test;

import java.util.List;

import static app.simplecloud.api.internal.networkcopy.StateRows.createId;
import static app.simplecloud.api.internal.networkcopy.StateRows.encodeId;
import static app.simplecloud.api.internal.networkcopy.StateRows.createPersistentServer;
import static app.simplecloud.api.internal.networkcopy.StateRows.createServer;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CopiedPersistentServerReaderTest {

    private static final int HOST = 0xc0;

    private static final NetworkState NETWORK = NetworkState.newBuilder()
            .addPersistentServers(createPersistentServer(1, "old").setCreatedAtMicros(1).setActive(true).addTags("eu"))
            .addPersistentServers(createPersistentServer(2, "new").setCreatedAtMicros(2).addTags("eu").addTags("main"))
            .addPersistentServers(createPersistentServer(3, "newest").setCreatedAtMicros(3).setActive(true)
                    .setServerhostId(encodeId(createId(HOST))))
            .addServers(createServerOf(1, 11, "AVAILABLE"))
            .addServers(createServerOf(1, 12, "INGAME"))
            .addServers(createServerOf(1, 13, "STOPPING"))
            .addMetrics(createMetrics(11, 4))
            .addMetrics(createMetrics(12, 5))
            .addMetrics(createMetrics(13, 6))
            .build();

    private final QueryCache cache = new QueryCacheImpl(CacheConfig.DEFAULT);
    private final CopiedPersistentServerReader reader =
            new CopiedPersistentServerReader(NetworkCopies.createContents(NETWORK), cache);

    @Test
    void listsPersistentServersLikeTheController() {
        assertEquals(List.of("newest", "new", "old"), listNames(null));
        assertEquals(List.of("newest", "old"), listNames(PersistentServerQuery.create().filterByActive(true)));
        assertEquals(List.of("newest"), listNames(PersistentServerQuery.create().filterByServerhostId(createId(HOST))));
        assertEquals(List.of("new"), listNames(PersistentServerQuery.create().filterByTags("eu", "main").limit(1)));
    }

    @Test
    void findsPersistentServers() {
        assertEquals("old", reader.findPersistentServerById(createId(1)).join().orElseThrow().getName());
        PersistentServer named = reader.findPersistentServerByName("new").join().orElseThrow();
        assertEquals(createId(2), named.getPersistentServerId());
        assertTrue(reader.findPersistentServerByName("missing").join().isEmpty());
    }

    @Test
    void countsPlayersOnServersThatAcceptThem() {
        PersistentServer persistentServer = reader.findPersistentServerByName("old").join().orElseThrow();

        assertEquals(9, persistentServer.getPlayerCount());
    }

    @Test
    void readsDropOlderCachedAnswers() {
        List<QueryKey> keys = List.of(
                PersistentServerCacheKeys.createIdKey(createId(1)),
                PersistentServerCacheKeys.createNameKey("old"),
                PersistentServerCacheKeys.createUnfilteredListKey()
        );
        keys.forEach(key -> cache.set(key, "older answer"));

        reader.findPersistentServerById(createId(1)).join();
        reader.findPersistentServerByName("old").join();
        reader.listPersistentServers(PersistentServerListRequest.capture(null)).join();

        keys.forEach(key -> assertNull(cache.get(key)));
    }

    @Test
    void leavesUnusualQueriesToTheController() {
        assertFalse(isAnswerableByCopy(PersistentServerQuery.create().filterByServerhostId("host-1")));
        assertFalse(isAnswerableByCopy(PersistentServerQuery.create().filterByTags("eu ")));
        assertFalse(isAnswerableByCopy(PersistentServerQuery.create().limit(501)));
    }

    private List<String> listNames(PersistentServerQuery query) {
        PersistentServerListRequest request = PersistentServerListRequest.capture(query);
        return reader.listPersistentServers(request).join().stream().map(PersistentServer::getName).toList();
    }

    private static boolean isAnswerableByCopy(PersistentServerQuery query) {
        return PersistentServerListRequest.capture(query).isAnswerableByCopy();
    }

    private static StateServer createServerOf(int persistentServerId, int serverId, String state) {
        return createServer(serverId, serverId)
                .setPersistentServerId(encodeId(createId(persistentServerId)))
                .setState(state)
                .build();
    }

    private static StateServerMetrics createMetrics(int serverId, int count) {
        return StateServerMetrics.newBuilder().setServerId(encodeId(createId(serverId))).setPlayerCount(count).build();
    }
}
