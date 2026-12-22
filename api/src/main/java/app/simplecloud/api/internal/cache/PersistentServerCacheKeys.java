package app.simplecloud.api.internal.cache;

import app.simplecloud.api.cache.QueryKey;
import app.simplecloud.api.internal.web.SubmittedCollections;
import app.simplecloud.api.persistentserver.PersistentServerQuery;

import java.util.List;
import java.util.stream.Stream;

/**
 * Names the cache entries that hold persistent servers. Callers of the public cache rely on these
 * keys, so changing one is a breaking change.
 */
public final class PersistentServerCacheKeys {

    /**
     * Patterns for every list and every entry by name. A new or changed persistent server can enter
     * or leave any of them.
     */
    public static final List<QueryKey> LIST_AND_NAME_PATTERNS = List.of(
            QueryKey.of("persistentServers"),
            QueryKey.of("persistentServer", "name")
    );

    /**
     * Patterns for every entry that an edited persistent server can leave outdated, besides its own. Servers
     * are among them, because each one embeds the persistent server it runs from. Creating or deleting a
     * persistent server leaves them alone: a new one has no servers yet, and the controller refuses to delete
     * one that still has servers.
     */
    public static final List<QueryKey> OUTDATED_BY_EDIT = Stream.concat(
            LIST_AND_NAME_PATTERNS.stream(),
            ServerCacheKeys.ALL_ENTRIES.stream()
    ).toList();

    private PersistentServerCacheKeys() {
    }

    public static QueryKey byId(String id) {
        return QueryKey.of("persistentServer", id);
    }

    public static QueryKey byName(String name) {
        return QueryKey.of("persistentServer", "name", name);
    }

    public static QueryKey unfilteredList() {
        return QueryKey.of("persistentServers");
    }

    /** Copies the tags of the query, because the key hashes them once. */
    public static QueryKey byQuery(PersistentServerQuery query) {
        return QueryKey.of("persistentServers", "query",
                query.getActive(),
                query.getServerhostId(),
                SubmittedCollections.copyFilter(query.getTags()),
                query.getLimit()
        );
    }
}
