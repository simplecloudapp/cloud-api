package app.simplecloud.api.internal.cache;

import app.simplecloud.api.cache.QueryKey;
import app.simplecloud.api.internal.web.SubmittedCollections;
import app.simplecloud.api.server.ServerQuery;

import java.util.List;

/**
 * Names the cache entries that hold servers. Callers of the public cache rely on these keys, so
 * changing one is a breaking change.
 */
public final class ServerCacheKeys {

    /**
     * Patterns for every list and every entry by numerical ID. A new or changed server can enter or
     * leave any of them.
     */
    public static final List<QueryKey> LIST_AND_NUMERICAL_ID_PATTERNS = List.of(
            QueryKey.of("servers"),
            QueryKey.of("server", "numerical")
    );

    /** Patterns for every entry that holds a server. */
    static final List<QueryKey> ALL_ENTRIES = List.of(
            QueryKey.of("servers"),
            QueryKey.of("server")
    );

    private ServerCacheKeys() {
    }

    public static QueryKey byId(String id) {
        return QueryKey.of("server", id);
    }

    public static QueryKey byNumericalId(String groupName, int numericalId) {
        return QueryKey.of("server", "numerical", groupName, numericalId);
    }

    public static QueryKey unfilteredList() {
        return QueryKey.of("servers");
    }

    public static QueryKey byGroupName(String groupName) {
        return QueryKey.of("servers", "group", groupName);
    }

    /** Copies the lists of the query, because the key hashes them once. */
    public static QueryKey byQuery(ServerQuery query) {
        return QueryKey.of("servers", "query",
                SubmittedCollections.copyFilter(query.getServerGroupIds()),
                SubmittedCollections.copyFilter(query.getStates()),
                query.getServerhostId(),
                query.getPersistentServerId(),
                SubmittedCollections.copyFilter(query.getServerGroupTypes()),
                SubmittedCollections.copyFilter(query.getServerGroupNames()),
                SubmittedCollections.copyFilter(query.getServerGroupTags()),
                SubmittedCollections.copyFilter(query.getNumericalIds()),
                query.getSortBy(),
                query.getSortOrder()
        );
    }
}
