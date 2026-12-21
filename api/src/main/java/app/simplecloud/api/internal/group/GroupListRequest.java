package app.simplecloud.api.internal.group;

import app.simplecloud.api.cache.QueryKey;
import app.simplecloud.api.group.GroupQuery;
import app.simplecloud.api.group.GroupServerType;
import app.simplecloud.api.internal.cache.GroupCacheKeys;
import org.jetbrains.annotations.Nullable;

/**
 * The filters of one group list, captured when the caller asks for it. A {@link GroupQuery} stays
 * mutable, but the cache key, the first request and later refreshes must all describe the same list.
 */
record GroupListRequest(
        QueryKey cacheKey,
        @Nullable GroupServerType type,
        @Nullable String tag,
        @Nullable Integer limit
) {

    static GroupListRequest capture(@Nullable GroupQuery query) {
        if (query == null) {
            return new GroupListRequest(GroupCacheKeys.all(), null, null, null);
        }

        GroupServerType type = query.getType();
        String tag = query.getTag();
        Integer limit = query.getLimit();
        return new GroupListRequest(GroupCacheKeys.byFilters(type, tag, limit), type, tag, limit);
    }
}
