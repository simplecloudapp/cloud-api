package app.simplecloud.api.internal.cache;

import app.simplecloud.api.cache.QueryKey;
import app.simplecloud.api.internal.web.CollectionCopies;
import app.simplecloud.api.persistentserver.PersistentServerQuery;

import java.util.List;

/**
 * Names the cache entries that hold persistent servers. Callers of the public cache rely on these
 * keys, so changing one is a breaking change.
 */
public final class PersistentServerCacheKeys {

    /**
     * Patterns for every entry that a new, changed or deleted persistent server can leave outdated, besides its own.
     * Servers are among them, because each one embeds the persistent server it runs from.
     */
    public static final List<QueryKey> OUTDATED_BY_CHANGE = List.of(
            QueryKey.of("persistentServers"),
            QueryKey.of("persistentServer", "name"),
            QueryKey.of("servers"),
            QueryKey.of("server")
    );

    private PersistentServerCacheKeys() {
    }

    public static QueryKey createIdKey(String id) {
        return QueryKey.of("persistentServer", id);
    }

    public static QueryKey createNameKey(String name) {
        return QueryKey.of("persistentServer", "name", name);
    }

    public static QueryKey createUnfilteredListKey() {
        return QueryKey.of("persistentServers");
    }

    /** Copies the tags of the query, because the key hashes them once. */
    public static QueryKey createQueryListKey(PersistentServerQuery query) {
        return QueryKey.of("persistentServers", "query",
                query.getActive(),
                query.getServerhostId(),
                CollectionCopies.copyFilter(query.getTags()),
                query.getLimit()
        );
    }
}
