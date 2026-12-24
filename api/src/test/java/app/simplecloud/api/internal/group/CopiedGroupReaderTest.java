package app.simplecloud.api.internal.group;

import app.simplecloud.api.cache.CacheConfig;
import app.simplecloud.api.cache.QueryCache;
import app.simplecloud.api.cache.QueryKey;
import app.simplecloud.api.group.Group;
import app.simplecloud.api.group.GroupQuery;
import app.simplecloud.api.group.GroupServerType;
import app.simplecloud.api.internal.cache.GroupCacheKeys;
import app.simplecloud.api.internal.cache.QueryCacheImpl;
import app.simplecloud.api.internal.networkcopy.NetworkCopies;
import build.buf.gen.simplecloud.controller.v2.NetworkState;
import org.junit.jupiter.api.Test;

import java.util.List;

import static app.simplecloud.api.internal.networkcopy.StateRows.createId;
import static app.simplecloud.api.internal.networkcopy.StateRows.createGroup;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CopiedGroupReaderTest {

    private static final NetworkState NETWORK = NetworkState.newBuilder()
            .addServerGroups(createGroup(2, "old").setCreatedAtMicros(1).addTags("eu"))
            .addServerGroups(createGroup(3, "new").setCreatedAtMicros(2).addTags("eu"))
            .addServerGroups(createGroup(1, "also new").setCreatedAtMicros(2).setType("PROXY"))
            .build();

    private final QueryCache cache = new QueryCacheImpl(CacheConfig.DEFAULT);
    private final CopiedGroupReader reader =
            new CopiedGroupReader(NetworkCopies.createContents(NETWORK), cache);

    @Test
    void listsGroupsLikeTheController() {
        assertEquals(List.of("also new", "new", "old"), listNames(null));
        assertEquals(List.of("also new"), listNames(GroupQuery.create().filterByType(GroupServerType.PROXY)));
        assertEquals(List.of("new"), listNames(GroupQuery.create().filterByTag("eu").limit(1)));
    }

    @Test
    void findsGroups() {
        assertEquals("old", reader.findGroupById(createId(2)).join().orElseThrow().getName());
        assertEquals(createId(3), reader.findGroupByName("new").join().orElseThrow().getServerGroupId());
        assertTrue(reader.findGroupById(createId(9)).join().isEmpty());
        assertTrue(reader.findGroupByName("New").join().isEmpty());
    }

    @Test
    void readsDropOlderCachedAnswers() {
        List<QueryKey> keys = List.of(
                GroupCacheKeys.createIdKey(createId(2)),
                GroupCacheKeys.createNameKey("old"),
                GroupCacheKeys.createUnfilteredListKey()
        );
        keys.forEach(key -> cache.set(key, "older answer"));

        reader.findGroupById(createId(2)).join();
        reader.findGroupByName("old").join();
        reader.listGroups(GroupListRequest.capture(null)).join();

        keys.forEach(key -> assertNull(cache.get(key)));
    }

    @Test
    void leavesUnusualQueriesToTheController() {
        assertFalse(isAnswerableByCopy(GroupQuery.create().filterByType(GroupServerType.UNKNOWN_SERVER)));
        assertFalse(isAnswerableByCopy(GroupQuery.create().filterByTag("eu,us")));
        assertFalse(isAnswerableByCopy(GroupQuery.create().limit(0)));
        assertFalse(isAnswerableByCopy(GroupQuery.create().limit(501)));
        assertTrue(isAnswerableByCopy(GroupQuery.create().limit(500)));
    }

    private List<String> listNames(GroupQuery query) {
        List<Group> groups = reader.listGroups(GroupListRequest.capture(query)).join();
        return groups.stream().map(Group::getName).toList();
    }

    private static boolean isAnswerableByCopy(GroupQuery query) {
        return GroupListRequest.capture(query).isAnswerableByCopy();
    }
}
