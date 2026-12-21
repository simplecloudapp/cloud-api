package app.simplecloud.api.internal.cache;

import app.simplecloud.api.cache.QueryKey;
import app.simplecloud.api.group.GroupServerType;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Names the cache entries that hold groups. Callers of the public cache rely on these keys, so
 * changing one is a breaking change.
 */
public final class GroupCacheKeys {

    /**
     * Patterns for every list and name lookup. A new or changed group can enter or leave any of
     * them.
     */
    public static final List<QueryKey> LOOKUPS = List.of(
            QueryKey.of("groups"),
            QueryKey.of("group", "name")
    );

    private GroupCacheKeys() {
    }

    public static QueryKey byId(String id) {
        return QueryKey.of("group", id);
    }

    public static QueryKey byName(String name) {
        return QueryKey.of("group", "name", name);
    }

    public static QueryKey all() {
        return QueryKey.of("groups");
    }

    public static QueryKey byFilters(
            @Nullable GroupServerType type,
            @Nullable String tag,
            @Nullable Integer limit
    ) {
        return QueryKey.of("groups", "query", type, tag, limit);
    }
}
