package app.simplecloud.api.internal.cache;

import app.simplecloud.api.cache.QueryKey;
import app.simplecloud.api.group.GroupQuery;

import java.util.List;

/**
 * Names the cache entries that hold groups. Callers of the public cache rely on these keys, so
 * changing one is a breaking change.
 */
public final class GroupCacheKeys {

    /**
     * Patterns for every entry that a new, changed or deleted group can leave outdated, besides its own.
     * Servers are among them, because each one embeds the group it runs from.
     */
    public static final List<QueryKey> OUTDATED_BY_CHANGE = List.of(
            QueryKey.of("groups"),
            QueryKey.of("group", "name"),
            QueryKey.of("servers"),
            QueryKey.of("server")
    );

    private GroupCacheKeys() {
    }

    public static QueryKey createIdKey(String id) {
        return QueryKey.of("group", id);
    }

    public static QueryKey createNameKey(String name) {
        return QueryKey.of("group", "name", name);
    }

    public static QueryKey createUnfilteredListKey() {
        return QueryKey.of("groups");
    }

    public static QueryKey createQueryListKey(GroupQuery query) {
        return QueryKey.of("groups", "query", query.getType(), query.getTag(), query.getLimit());
    }
}
