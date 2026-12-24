package app.simplecloud.api.internal.persistentserver;

import app.simplecloud.api.cache.QueryKey;
import app.simplecloud.api.internal.cache.PersistentServerCacheKeys;
import app.simplecloud.api.internal.networkcopy.AnswerableFilters;
import app.simplecloud.api.internal.web.CollectionCopies;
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
            return new PersistentServerListRequest(PersistentServerCacheKeys.createUnfilteredListKey(), null, null, null, null);
        }

        return new PersistentServerListRequest(
                PersistentServerCacheKeys.createQueryListKey(query),
                query.getActive(),
                query.getServerhostId(),
                CollectionCopies.copyFilter(query.getTags()),
                query.getLimit()
        );
    }

    /** Returns whether the network copy gives the same answer. See {@link AnswerableFilters} for the exceptions. */
    boolean isAnswerableByCopy() {
        return AnswerableFilters.isAnswerableId(serverhostId)
                && AnswerableFilters.areAnswerableTexts(tags)
                && AnswerableFilters.isAnswerableLimit(limit);
    }
}
