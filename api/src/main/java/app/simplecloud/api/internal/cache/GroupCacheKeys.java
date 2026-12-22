package app.simplecloud.api.internal.cache;

import app.simplecloud.api.cache.QueryKey;
import app.simplecloud.api.group.GroupQuery;

import java.util.List;
import java.util.stream.Stream;

/**
 * Names the cache entries that hold groups. Callers of the public cache rely on these keys, so
 * changing one is a breaking change.
 */
public final class GroupCacheKeys {

    /**
     * Patterns for every list and every entry by name. A new or changed group can enter or leave
     * any of them.
     */
    public static final List<QueryKey> LIST_AND_NAME_PATTERNS = List.of(
            QueryKey.of("groups"),
            QueryKey.of("group", "name")
    );

    /**
     * Patterns for every entry that an edited group can leave outdated, besides its own. Servers
     * are among them, because each one embeds the group it runs from. Creating or deleting a
     * group leaves them alone: a new one has no servers yet, and the controller refuses to delete
     * one that still has servers.
     */
    public static final List<QueryKey> OUTDATED_BY_EDIT = Stream.concat(
            LIST_AND_NAME_PATTERNS.stream(),
            ServerCacheKeys.ALL_ENTRIES.stream()
    ).toList();

    private GroupCacheKeys() {
    }

    public static QueryKey byId(String id) {
        return QueryKey.of("group", id);
    }

    public static QueryKey byName(String name) {
        return QueryKey.of("group", "name", name);
    }

    public static QueryKey unfilteredList() {
        return QueryKey.of("groups");
    }

    public static QueryKey byQuery(GroupQuery query) {
        return QueryKey.of("groups", "query", query.getType(), query.getTag(), query.getLimit());
    }
}
