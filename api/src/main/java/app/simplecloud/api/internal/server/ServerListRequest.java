package app.simplecloud.api.internal.server;

import app.simplecloud.api.cache.QueryKey;
import app.simplecloud.api.group.GroupServerType;
import app.simplecloud.api.internal.cache.ServerCacheKeys;
import app.simplecloud.api.internal.web.CollectionCopies;
import app.simplecloud.api.internal.web.FilterChecks;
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

    private static final List<String> SORT_FIELDS = List.of("created_at", "updated_at", "numerical_id", "state");
    private static final List<String> SORT_ORDERS = List.of("asc", "desc");

    ServerListRequest {
        FilterChecks.checkIds("group ID", serverGroupIds);
        FilterChecks.checkKnown("state", states, ServerState.UNKNOWN_STATE);
        FilterChecks.checkId("serverhost ID", serverhostId);
        FilterChecks.checkId("persistent server ID", persistentServerId);
        FilterChecks.checkKnown("group type", serverGroupTypes, GroupServerType.UNKNOWN_SERVER);
        FilterChecks.checkNames("group name", serverGroupNames);
        FilterChecks.checkNames("group tag", serverGroupTags);
        FilterChecks.checkNoNulls("numerical ID", numericalIds);
        FilterChecks.checkOneOf("sort field", sortBy, SORT_FIELDS);
        FilterChecks.checkOneOf("sort order", sortOrder, SORT_ORDERS);
    }

    static ServerListRequest capture(@Nullable ServerQuery query) {
        if (query == null) {
            return createWithGroupNames(ServerCacheKeys.createUnfilteredListKey(), null);
        }

        return new ServerListRequest(
                ServerCacheKeys.createQueryListKey(query),
                CollectionCopies.copyList(query.getServerGroupIds()),
                CollectionCopies.copyList(query.getStates()),
                query.getServerhostId(),
                query.getPersistentServerId(),
                CollectionCopies.copyList(query.getServerGroupTypes()),
                CollectionCopies.copyList(query.getServerGroupNames()),
                CollectionCopies.copyList(query.getServerGroupTags()),
                CollectionCopies.copyList(query.getNumericalIds()),
                query.getSortBy(),
                query.getSortOrder()
        );
    }

    static ServerListRequest createForGroup(String groupName) {
        QueryKey cacheKey = ServerCacheKeys.createGroupNameListKey(groupName);
        return createWithGroupNames(cacheKey, Collections.singletonList(groupName));
    }

    private static ServerListRequest createWithGroupNames(QueryKey cacheKey, @Nullable List<String> groupNames) {
        return new ServerListRequest(cacheKey, null, null, null, null, null, groupNames, null, null, null, null);
    }

    /** Returns whether a filter asks for the server's group or persistent server. */
    boolean hasBaseFilter() {
        return !isNullOrEmpty(serverGroupNames) || !isNullOrEmpty(serverGroupTypes) || !isNullOrEmpty(serverGroupTags);
    }

    /** Returns whether the filters name exactly one server, by its group name and numerical ID. */
    boolean isExactLookup() {
        return hasOneValue(serverGroupNames)
                && hasOneValue(numericalIds)
                && isNullOrEmpty(serverGroupIds)
                && isNullOrEmpty(states)
                && serverhostId == null
                && persistentServerId == null
                && isNullOrEmpty(serverGroupTypes)
                && isNullOrEmpty(serverGroupTags)
                && sortBy == null
                && sortOrder == null;
    }

    private static boolean hasOneValue(@Nullable List<?> values) {
        return values != null && values.size() == 1;
    }

    private static boolean isNullOrEmpty(@Nullable List<?> values) {
        return values == null || values.isEmpty();
    }
}
