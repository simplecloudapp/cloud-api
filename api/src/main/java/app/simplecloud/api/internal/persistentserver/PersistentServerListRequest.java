package app.simplecloud.api.internal.persistentserver;

import app.simplecloud.api.cache.QueryKey;
import app.simplecloud.api.internal.cache.PersistentServerCacheKeys;
import app.simplecloud.api.persistentserver.PersistentServerQuery;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * The filters of one persistent server list, captured when the caller asks for it. A
 * {@link PersistentServerQuery} stays mutable, but the cache key, the first request and later
 * refreshes must all describe the same list.
 */
record PersistentServerListRequest(
        QueryKey cacheKey,
        @Nullable Boolean active,
        @Nullable String serverhostId,
        @Nullable List<String> tags,
        @Nullable Integer limit
) {

    static PersistentServerListRequest capture(@Nullable PersistentServerQuery query) {
        if (query == null) {
            return new PersistentServerListRequest(PersistentServerCacheKeys.all(), null, null, null, null);
        }

        Boolean active = query.getActive();
        String serverhostId = query.getServerhostId();
        List<String> queriedTags = query.getTags();
        List<String> tags = queriedTags == null ? null : List.copyOf(queriedTags);
        Integer limit = query.getLimit();

        QueryKey cacheKey = PersistentServerCacheKeys.byFilters(active, serverhostId, tags, limit);
        return new PersistentServerListRequest(cacheKey, active, serverhostId, tags, limit);
    }
}
