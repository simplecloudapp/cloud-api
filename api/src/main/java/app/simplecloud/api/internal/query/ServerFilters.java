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

    public static ServerFilters copyOf(ServerQuery query) {
        return new ServerFilters(
                copyList(query.getServerGroupIds()),
                copyList(query.getStates()),
                query.getServerhostId(),
                query.getPersistentServerId(),
                copyList(query.getServerGroupTypes()),
                copyList(query.getServerGroupNames()),
                copyList(query.getServerGroupTags()),
                copyList(query.getNumericalIds()),
                query.getSortBy(),
                query.getSortOrder()
        );
    }

    @Nullable
    private static <T> List<T> copyList(@Nullable List<T> values) {
        return values == null ? null : List.copyOf(values);
    }
}
