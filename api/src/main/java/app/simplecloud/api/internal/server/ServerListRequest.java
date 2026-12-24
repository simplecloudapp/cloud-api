package app.simplecloud.api.internal.server;

import app.simplecloud.api.cache.QueryKey;
import app.simplecloud.api.group.GroupServerType;
import app.simplecloud.api.internal.cache.ServerCacheKeys;
import app.simplecloud.api.internal.networkcopy.AnswerableFilters;
import app.simplecloud.api.internal.web.CollectionCopies;
import app.simplecloud.api.server.ServerQuery;
import app.simplecloud.api.server.ServerState;
import org.jetbrains.annotations.Nullable;

import java.util.Collections;
import java.util.List;
import java.util.Set;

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

    private static final Set<String> SORT_FIELDS = Set.of("created_at", "updated_at", "numerical_id", "state");
    private static final Set<String> SORT_ORDERS = Set.of("asc", "desc");

    static ServerListRequest capture(@Nullable ServerQuery query) {
        if (query == null) {
            return createWithGroupNames(ServerCacheKeys.createUnfilteredListKey(), null);
        }

        return new ServerListRequest(
                ServerCacheKeys.createQueryListKey(query),
                CollectionCopies.copyFilter(query.getServerGroupIds()),
                CollectionCopies.copyFilter(query.getStates()),
                query.getServerhostId(),
                query.getPersistentServerId(),
                CollectionCopies.copyFilter(query.getServerGroupTypes()),
                CollectionCopies.copyFilter(query.getServerGroupNames()),
                CollectionCopies.copyFilter(query.getServerGroupTags()),
                CollectionCopies.copyFilter(query.getNumericalIds()),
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

    /** Returns whether the network copy gives the same answer. See {@link AnswerableFilters} for the exceptions. */
    boolean isAnswerableByCopy() {
        return hasAnswerableIds() && hasAnswerableTexts() && hasKnownEnums() && hasKnownOrder();
    }

    private boolean hasAnswerableIds() {
        return AnswerableFilters.areAnswerableIds(serverGroupIds)
                && AnswerableFilters.isAnswerableId(serverhostId)
                && AnswerableFilters.isAnswerableId(persistentServerId);
    }

    private boolean hasAnswerableTexts() {
        return AnswerableFilters.areAnswerableTexts(serverGroupNames)
                && AnswerableFilters.areAnswerableTexts(serverGroupTags);
    }

    private boolean hasKnownEnums() {
        boolean hasUnknownState = states != null && states.contains(ServerState.UNKNOWN_STATE);
        boolean hasUnknownType = serverGroupTypes != null && serverGroupTypes.contains(GroupServerType.UNKNOWN_SERVER);
        return !hasUnknownState && !hasUnknownType;
    }

    private boolean hasKnownOrder() {
        boolean isKnownField = sortBy == null || SORT_FIELDS.contains(sortBy);
        boolean isKnownOrder = sortOrder == null || SORT_ORDERS.contains(sortOrder);
        return isKnownField && isKnownOrder;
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
