package app.simplecloud.api.internal.server;

import app.simplecloud.api.CloudApiException;
import app.simplecloud.api.group.GroupServerType;
import app.simplecloud.api.internal.web.FilterValues;
import app.simplecloud.api.server.ServerQuery;
import app.simplecloud.api.server.ServerState;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * The filters and order of a server list read, checked and captured when the read starts, so that later changes to
 * the {@link ServerQuery} do not affect it. An empty list filters nothing. Ids are in lower case.
 *
 * @param sortBy    created_at, updated_at, numerical_id or state, or null for the Controller's default order
 * @param sortOrder asc or desc, or null for asc
 */
record ServerFilter(
        List<String> serverGroupIds,
        List<ServerState> states,
        @Nullable String serverhostId,
        @Nullable String persistentServerId,
        List<GroupServerType> types,
        List<String> names,
        List<String> tags,
        List<Integer> numericalIds,
        @Nullable String sortBy,
        @Nullable String sortOrder
) {

    private static final List<String> SORT_FIELDS = List.of("created_at", "updated_at", "numerical_id", "state");
    private static final List<String> SORT_ORDERS = List.of("asc", "desc");

    static final ServerFilter NO_FILTER =
            new ServerFilter(List.of(), List.of(), null, null, List.of(), List.of(), List.of(), List.of(), null, null);

    /**
     * @throws CloudApiException with {@link CloudApiException.Reason#INVALID_REQUEST} for a value the Controller
     *                           rejects or would read differently
     */
    static ServerFilter of(@Nullable ServerQuery query) {
        if (query == null) {
            return NO_FILTER;
        }
        return new ServerFilter(
                FilterValues.requireUuids(query.getServerGroupIds(), "server group ID"),
                requireKnownStates(query.getStates()),
                query.getServerhostId() == null ? null
                        : FilterValues.requireUuid(query.getServerhostId(), "serverhost ID"),
                query.getPersistentServerId() == null ? null
                        : FilterValues.requireUuid(query.getPersistentServerId(), "persistent server ID"),
                requireKnownTypes(query.getServerGroupTypes()),
                FilterValues.requireNames(query.getServerGroupNames(), "server group name"),
                FilterValues.requireNames(query.getServerGroupTags(), "server group tag"),
                FilterValues.requireElements(query.getNumericalIds(), "numerical ID"),
                requireOneOf(query.getSortBy(), SORT_FIELDS, "sort field"),
                requireOneOf(query.getSortOrder(), SORT_ORDERS, "sort order")
        );
    }

    /**
     * The servers of the group or persistent server with this name. Check the name first.
     */
    static ServerFilter ofGroupName(String groupName) {
        return new ServerFilter(List.of(), List.of(), null, null, List.of(), List.of(groupName), List.of(), List.of(),
                null, null);
    }

    /**
     * The servers with this numerical id of the group or persistent server with this name. Check the name first.
     */
    static ServerFilter ofGroupNameAndNumericalId(String groupName, int numericalId) {
        return new ServerFilter(List.of(), List.of(), null, null, List.of(), List.of(groupName), List.of(),
                List.of(numericalId), null, null);
    }

    private static List<ServerState> requireKnownStates(@Nullable List<ServerState> states) {
        List<ServerState> checked = FilterValues.requireElements(states, "server state");
        if (checked.contains(ServerState.UNKNOWN_STATE)) {
            throw FilterValues.invalid("UNKNOWN_STATE is not a server state to filter by");
        }
        return checked;
    }

    private static List<GroupServerType> requireKnownTypes(@Nullable List<GroupServerType> types) {
        List<GroupServerType> checked = FilterValues.requireElements(types, "server group type");
        if (checked.contains(GroupServerType.UNKNOWN_SERVER)) {
            throw FilterValues.invalid("UNKNOWN_SERVER is not a server group type to filter by");
        }
        return checked;
    }

    private static @Nullable String requireOneOf(@Nullable String value, List<String> allowed, String what) {
        if (value != null && !allowed.contains(value)) {
            throw FilterValues.invalid(what + " must be one of " + allowed + ": " + value);
        }
        return value;
    }
}
