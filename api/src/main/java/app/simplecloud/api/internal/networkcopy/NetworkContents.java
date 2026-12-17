package app.simplecloud.api.internal.networkcopy;

import app.simplecloud.api.group.Group;
import app.simplecloud.api.internal.model.GroupImpl;
import app.simplecloud.api.internal.model.PersistentServerImpl;
import app.simplecloud.api.internal.model.ServerDetails;
import app.simplecloud.api.internal.model.ServerImpl;
import app.simplecloud.api.internal.model.ServerMetrics;
import app.simplecloud.api.internal.networkcopy.IndexedNetworkState.GroupDetails;
import app.simplecloud.api.internal.networkcopy.IndexedNetworkState.PersistentServerDetails;
import app.simplecloud.api.internal.query.GroupFilters;
import app.simplecloud.api.internal.query.PersistentServerFilters;
import app.simplecloud.api.internal.query.ServerFilters;
import app.simplecloud.api.persistentserver.PersistentServer;
import app.simplecloud.api.server.Server;
import app.simplecloud.api.server.ServerQuery;
import app.simplecloud.api.server.ServerState;
import org.jetbrains.annotations.Nullable;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class NetworkContents {
    private final long historyId;
    private final long revision;
    private final Map<String, Group> groupsById;
    private final Map<String, PersistentServer> persistentServersById;
    private final Map<String, ServerImpl> serversById;
    private final List<Group> groups;
    private final List<PersistentServer> persistentServers;
    private final List<Server> servers;

    NetworkContents(IndexedNetworkState state) {
        historyId = state.historyId();
        revision = state.revision();

        List<ServerDetails> serverDetails = state.sortedServers();
        Map<String, Integer> playerCounts = countPlayersByPersistentServerId(serverDetails, state);

        groupsById = buildGroupsById(state.sortedGroups());
        persistentServersById = buildPersistentServersById(state.sortedPersistentServers(), playerCounts);
        serversById = buildServersById(serverDetails, state);

        groups = List.copyOf(groupsById.values());
        persistentServers = List.copyOf(persistentServersById.values());
        servers = List.copyOf(serversById.values());
    }

    private static Map<String, Integer> countPlayersByPersistentServerId(
            List<ServerDetails> servers, IndexedNetworkState state) {
        Map<String, Integer> counts = new HashMap<>();
        for (ServerDetails server : servers) {
            if (server.persistentServerId() == null) {
                continue;
            }
            if (server.state() != ServerState.AVAILABLE && server.state() != ServerState.INGAME) {
                continue;
            }
            ServerMetrics metrics = state.metricsFor(server.serverId());
            counts.merge(server.persistentServerId(), metrics.playerCount(), Integer::sum);
        }
        return counts;
    }

    private static Map<String, Group> buildGroupsById(List<GroupDetails> groups) {
        Map<String, Group> byId = new LinkedHashMap<>();
        for (GroupDetails details : groups) {
            Group group = new GroupImpl(details.id(), details.settings());
            byId.put(details.id(), group);
        }
        return byId;
    }

    private static Map<String, PersistentServer> buildPersistentServersById(
            List<PersistentServerDetails> servers, Map<String, Integer> playerCounts) {
        Map<String, PersistentServer> byId = new LinkedHashMap<>();
        for (PersistentServerDetails details : servers) {
            int players = playerCounts.getOrDefault(details.id(), 0);
            PersistentServer server = new PersistentServerImpl(
                    details.id(), details.settings(), details.serverhostId(), players);
            byId.put(details.id(), server);
        }
        return byId;
    }

    private Map<String, ServerImpl> buildServersById(List<ServerDetails> servers, IndexedNetworkState state) {
        Map<String, ServerImpl> byId = new LinkedHashMap<>();
        for (ServerDetails details : servers) {
            Group group = groupsById.get(details.serverGroupId());
            PersistentServer persistentServer = persistentServersById.get(details.persistentServerId());
            ServerMetrics metrics = state.metricsFor(details.serverId());
            ServerImpl server = new ServerImpl(details, metrics, group, persistentServer);
            byId.put(details.serverId(), server);
        }
        return byId;
    }

    public long historyId() {
        return historyId;
    }

    public long revision() {
        return revision;
    }

    boolean includes(StateRevision change) {
        return historyId == change.historyId() && Long.compareUnsigned(revision, change.revision()) >= 0;
    }

    public @Nullable Server findServerById(String id) {
        return serversById.get(id);
    }

    public @Nullable Server findServerByNumericalId(String groupName, int numericalId) {
        ServerQuery query = ServerQuery.create();
        query.filterByServerGroupName(groupName);
        query.filterByNumericalId(numericalId);
        ServerFilters filters = ServerFilters.copyOf(query);
        for (ServerImpl server : serversById.values()) {
            if (QueryFilters.matches(server, filters)) {
                return server;
            }
        }
        return null;
    }

    public List<Server> listServers(@Nullable ServerFilters filters) {
        if (filters == null) {
            return servers;
        }
        List<Server> matching = new ArrayList<>();
        for (ServerImpl server : serversById.values()) {
            if (QueryFilters.matches(server, filters)) {
                matching.add(server);
            }
        }
        sortServers(matching, filters);
        return List.copyOf(matching);
    }

    public @Nullable Group findGroupById(String id) {
        return groupsById.get(id);
    }

    public @Nullable Group findGroupByName(String name) {
        for (Group group : groups) {
            if (name.equals(group.getName())) {
                return group;
            }
        }
        return null;
    }

    public List<Group> listGroups(@Nullable GroupFilters filters) {
        if (filters == null) {
            return groups;
        }
        List<Group> matching = new ArrayList<>();
        for (Group group : groups) {
            if (QueryFilters.matches(group, filters)) {
                matching.add(group);
            }
        }
        return limitResults(matching, filters.limit());
    }

    public @Nullable PersistentServer findPersistentServerById(String id) {
        return persistentServersById.get(id);
    }

    public @Nullable PersistentServer findPersistentServerByName(String name) {
        for (PersistentServer persistentServer : persistentServers) {
            if (name.equals(persistentServer.getName())) {
                return persistentServer;
            }
        }
        return null;
    }

    public List<PersistentServer> listPersistentServers(@Nullable PersistentServerFilters filters) {
        if (filters == null) {
            return persistentServers;
        }
        List<PersistentServer> matching = new ArrayList<>();
        for (PersistentServer persistentServer : persistentServers) {
            if (QueryFilters.matches(persistentServer, filters)) {
                matching.add(persistentServer);
            }
        }
        return limitResults(matching, filters.limit());
    }

    private static void sortServers(List<Server> servers, ServerFilters filters) {
        String field = filters.sortBy();
        if (field == null || field.isEmpty()) {
            return;
        }
        // Fractional seconds have variable width, so timestamps can sort incorrectly as text.
        Comparator<Server> order = switch (field) {
            case "created_at" -> Comparator.comparing(server -> Instant.parse(server.getCreatedAt()));
            case "updated_at" -> Comparator.comparing(server -> Instant.parse(server.getUpdatedAt()));
            case "numerical_id" -> Comparator.comparingInt(Server::getNumericalId);
            case "state" -> Comparator.comparing(server -> server.getState().name());
            default -> throw new IllegalStateException("unchecked sort field " + field);
        };
        servers.sort("desc".equals(filters.sortOrder()) ? order.reversed() : order);
    }

    private static <T> List<T> limitResults(List<T> matches, @Nullable Integer limit) {
        if (limit == null || limit >= matches.size()) {
            return List.copyOf(matches);
        }
        return List.copyOf(matches.subList(0, limit));
    }
}
