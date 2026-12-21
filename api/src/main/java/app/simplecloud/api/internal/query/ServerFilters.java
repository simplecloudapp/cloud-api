package app.simplecloud.api.internal.query;

import app.simplecloud.api.group.GroupServerType;
import app.simplecloud.api.server.ServerQuery;
import app.simplecloud.api.server.ServerState;
import org.jetbrains.annotations.Nullable;

import java.util.List;

public record ServerFilters(@Nullable List<String> serverGroupIds,
                            @Nullable List<ServerState> states,
                            @Nullable String serverhostId,
                            @Nullable String persistentServerId,
                            @Nullable List<GroupServerType> serverGroupTypes,
                            @Nullable List<String> serverGroupNames,
                            @Nullable List<String> serverGroupTags,
                            @Nullable List<Integer> numericalIds,
                            @Nullable String sortBy,
                            @Nullable String sortOrder) {

    public static final ServerFilters NONE = new ServerFilters(null, null);

    public ServerFilters {
        serverGroupIds = QueryChecks.copyList("group ids", serverGroupIds);
        serverGroupNames = QueryChecks.copyList("group names", serverGroupNames);
        serverGroupTags = QueryChecks.copyList("group tags", serverGroupTags);
        states = QueryChecks.copyList("states", states);
        serverGroupTypes = QueryChecks.copyList("group types", serverGroupTypes);
        numericalIds = QueryChecks.copyList("numerical ids", numericalIds);

        QueryChecks.checkIds("group id", serverGroupIds);
        QueryChecks.checkIdIfSet("persistent server id", persistentServerId);
        QueryChecks.checkIdIfSet("serverhost id", serverhostId);
        QueryChecks.checkNames("group name", serverGroupNames);
        QueryChecks.checkNames("group tag", serverGroupTags);
        QueryChecks.checkStates(states);
        QueryChecks.checkTypes(serverGroupTypes);
        QueryChecks.checkSortField(sortBy);
        QueryChecks.checkSortOrder(sortOrder);
    }

    public static ServerFilters forGroup(String groupName) {
        return new ServerFilters(List.of(groupName), null);
    }

    public static ServerFilters forServer(String groupName, int numericalId) {
        return new ServerFilters(List.of(groupName), List.of(numericalId));
    }

    private ServerFilters(@Nullable List<String> serverGroupNames, @Nullable List<Integer> numericalIds) {
        this(null, null, null, null, null, serverGroupNames, null, numericalIds, null, null);
    }

    public static @Nullable ServerFilters copyOf(@Nullable ServerQuery query) {
        if (query == null) {
            return null;
        }
        return new ServerFilters(
                query.getServerGroupIds(),
                query.getStates(),
                query.getServerhostId(),
                query.getPersistentServerId(),
                query.getServerGroupTypes(),
                query.getServerGroupNames(),
                query.getServerGroupTags(),
                query.getNumericalIds(),
                query.getSortBy(),
                query.getSortOrder()
        );
    }
}
