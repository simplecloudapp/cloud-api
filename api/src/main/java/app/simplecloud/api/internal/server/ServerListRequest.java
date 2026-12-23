package app.simplecloud.api.internal.server;

import app.simplecloud.api.cache.QueryKey;
import app.simplecloud.api.group.GroupServerType;
import app.simplecloud.api.internal.cache.ServerCacheKeys;
import app.simplecloud.api.internal.web.SubmittedCollections;
import app.simplecloud.api.server.ServerQuery;
import app.simplecloud.api.server.ServerState;
import org.jetbrains.annotations.Nullable;

import java.util.Collections;
import java.util.List;

/**
 * The filters of one server list, captured when the caller asks for it. A {@link ServerQuery} stays
 * mutable, but the cache key, the first request, its retries, later refreshes and the log must all
 * describe the same list.
 */
record ServerListRequest(
        QueryKey cacheKey,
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

    static ServerListRequest capture(@Nullable ServerQuery query) {
        if (query == null) {
            return limitedTo(ServerCacheKeys.unfilteredList(), null, null);
        }

        return new ServerListRequest(
                ServerCacheKeys.byQuery(query),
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

    static ServerListRequest inGroup(String groupName) {
        QueryKey cacheKey = ServerCacheKeys.byGroupName(groupName);
        return limitedTo(cacheKey, Collections.singletonList(groupName), null);
    }

    static ServerListRequest withNumericalId(String groupName, int numericalId) {
        QueryKey cacheKey = ServerCacheKeys.byNumericalId(groupName, numericalId);
        return limitedTo(cacheKey, Collections.singletonList(groupName), List.of(numericalId));
    }

    private static ServerListRequest limitedTo(
            QueryKey cacheKey,
            @Nullable List<String> groupNames,
            @Nullable List<Integer> numericalIds
    ) {
        return new ServerListRequest(cacheKey, null, null, null, null, null, groupNames, null, numericalIds, null, null);
    }

    /** Returns whether the filters name exactly one server, by its group name and numerical ID. */
    boolean isExactLookup() {
        return hasOneValue(serverGroupNames)
                && hasOneValue(numericalIds)
                && isNullOrEmpty(serverGroupIds)
                && isNullOrEmpty(states)
                && isNullOrBlank(serverhostId)
                && isNullOrBlank(persistentServerId)
                && isNullOrEmpty(serverGroupTypes)
                && isNullOrEmpty(serverGroupTags)
                && isNullOrBlank(sortBy)
                && isNullOrBlank(sortOrder);
    }

    private static boolean hasOneValue(@Nullable List<?> values) {
        return values != null && values.size() == 1;
    }

    private static boolean isNullOrEmpty(@Nullable List<?> values) {
        return values == null || values.isEmpty();
    }

    private static boolean isNullOrBlank(@Nullable String value) {
        return value == null || value.isBlank();
    }
}
