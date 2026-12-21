package app.simplecloud.api.internal.cache;

import app.simplecloud.api.cache.QueryKey;
import app.simplecloud.api.group.GroupServerType;
import app.simplecloud.api.server.ServerState;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Names the cache entries that hold servers. Callers of the public cache rely on these keys, so
 * changing one is a breaking change.
 */
public final class ServerCacheKeys {

    /**
     * Patterns for every list and numerical ID lookup. A new or changed server can enter or leave
     * any of them.
     */
    public static final List<QueryKey> LOOKUPS = List.of(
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

    public static QueryKey all() {
        return QueryKey.of("servers");
    }

    public static QueryKey byGroupName(String groupName) {
        return QueryKey.of("servers", "group", groupName);
    }

    /** The lists must be immutable, because the key hashes them once. */
    public static QueryKey byFilters(
            @Nullable List<String> serverGroupIds,
            @Nullable List<ServerState> states,
            @Nullable String serverhostId,
            @Nullable String persistentServerId,
            @Nullable List<GroupServerType> serverGroupTypes,
            @Nullable List<String> serverGroupNames,
            @Nullable List<String> serverGroupTags,
            @Nullable List<Integer> numericalIds,
            @Nullable String sortBy,
            @Nullable String sortOrder
    ) {
        return QueryKey.of("servers", "query",
                serverGroupIds,
                states,
                serverhostId,
                persistentServerId,
                serverGroupTypes,
                serverGroupNames,
                serverGroupTags,
                numericalIds,
                sortBy,
                sortOrder
        );
    }
}
