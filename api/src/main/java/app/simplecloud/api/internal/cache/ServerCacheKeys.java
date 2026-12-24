package app.simplecloud.api.internal.cache;

import app.simplecloud.api.cache.QueryKey;
import app.simplecloud.api.internal.web.CollectionCopies;
import app.simplecloud.api.server.ServerQuery;

import java.util.List;

/**
 * Names the cache entries that hold servers. Callers of the public cache rely on these keys, so
 * changing one is a breaking change.
 */
public final class ServerCacheKeys {

    /** Patterns for every entry that a new, changed or deleted server can leave outdated, besides its own. */
    public static final List<QueryKey> OUTDATED_BY_CHANGE = List.of(
            QueryKey.of("servers"),
            QueryKey.of("server", "numerical")
    );

    private ServerCacheKeys() {
    }

    public static QueryKey createIdKey(String id) {
        return QueryKey.of("server", id);
    }

    public static QueryKey createNumericalIdKey(String groupName, int numericalId) {
        return QueryKey.of("server", "numerical", groupName, numericalId);
    }

    public static QueryKey createUnfilteredListKey() {
        return QueryKey.of("servers");
    }

    public static QueryKey createGroupNameListKey(String groupName) {
        return QueryKey.of("servers", "group", groupName);
    }

    /** Copies the lists of the query, because the key hashes them once. */
    public static QueryKey createQueryListKey(ServerQuery query) {
        return QueryKey.of("servers", "query",
                CollectionCopies.copyFilter(query.getServerGroupIds()),
                CollectionCopies.copyFilter(query.getStates()),
                query.getServerhostId(),
                query.getPersistentServerId(),
                CollectionCopies.copyFilter(query.getServerGroupTypes()),
                CollectionCopies.copyFilter(query.getServerGroupNames()),
                CollectionCopies.copyFilter(query.getServerGroupTags()),
                CollectionCopies.copyFilter(query.getNumericalIds()),
                query.getSortBy(),
                query.getSortOrder()
        );
    }
}
