package app.simplecloud.api.internal.server;

import app.simplecloud.api.cache.QueryKey;
import app.simplecloud.api.group.GroupServerType;
import app.simplecloud.api.internal.cache.ServerCacheKeys;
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
            return limitedTo(ServerCacheKeys.all(), null, null);
        }

        List<String> serverGroupIds = copy(query.getServerGroupIds());
        List<ServerState> states = copy(query.getStates());
        String serverhostId = query.getServerhostId();
        String persistentServerId = query.getPersistentServerId();
        List<GroupServerType> serverGroupTypes = copy(query.getServerGroupTypes());
        List<String> serverGroupNames = copy(query.getServerGroupNames());
        List<String> serverGroupTags = copy(query.getServerGroupTags());
        List<Integer> numericalIds = copy(query.getNumericalIds());
        String sortBy = query.getSortBy();
        String sortOrder = query.getSortOrder();

        QueryKey cacheKey = ServerCacheKeys.byFilters(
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
        return new ServerListRequest(
                cacheKey,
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

    private static <T> @Nullable List<T> copy(@Nullable List<T> values) {
        return values == null ? null : List.copyOf(values);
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
