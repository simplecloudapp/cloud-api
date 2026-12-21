package app.simplecloud.api.internal.cache;

import app.simplecloud.api.cache.QueryKey;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.stream.Stream;

/**
 * Names the cache entries that hold persistent servers. Callers of the public cache rely on these
 * keys, so changing one is a breaking change.
 */
public final class PersistentServerCacheKeys {

    /**
     * Patterns for every list and name lookup. A new or changed persistent server can enter or
     * leave any of them.
     */
    public static final List<QueryKey> LOOKUPS = List.of(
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
            LOOKUPS.stream(),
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

    public static QueryKey all() {
        return QueryKey.of("persistentServers");
    }

    /** The tags must be immutable, because the key hashes them once. */
    public static QueryKey byFilters(
            @Nullable Boolean active,
            @Nullable String serverhostId,
            @Nullable List<String> tags,
            @Nullable Integer limit
    ) {
        return QueryKey.of("persistentServers", "query", active, serverhostId, tags, limit);
    }
}
