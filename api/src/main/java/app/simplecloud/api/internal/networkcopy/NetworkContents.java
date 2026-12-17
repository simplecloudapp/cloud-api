package app.simplecloud.api.internal.networkcopy;

import app.simplecloud.api.group.Group;
import app.simplecloud.api.group.GroupQuery;
import app.simplecloud.api.internal.model.GroupImpl;
import app.simplecloud.api.internal.model.PersistentServerImpl;
import app.simplecloud.api.internal.model.ServerImpl;
import app.simplecloud.api.persistentserver.PersistentServer;
import app.simplecloud.api.persistentserver.PersistentServerQuery;
import app.simplecloud.api.server.Server;
import app.simplecloud.api.server.ServerQuery;
import app.simplecloud.api.web.models.ModelsPersistentServerSummary;
import app.simplecloud.api.web.models.ModelsServerGroupSummary;
import app.simplecloud.api.web.models.ModelsServerSummary;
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

    // A stable sort uses the Controller's default order to break ties. Supply all lists in that order.
    NetworkContents(long historyId,
                    long revision,
                    List<ModelsServerSummary> serverSummaries,
                    List<ModelsServerGroupSummary> groupSummaries,
                    List<ModelsPersistentServerSummary> persistentServerSummaries) {
        this.historyId = historyId;
        this.revision = revision;

        groupsById = buildGroupsById(groupSummaries);
        groups = List.copyOf(groupsById.values());

        Map<String, Integer> playerCounts = countPlayersByPersistentServerId(serverSummaries);
        persistentServersById = buildPersistentServersById(persistentServerSummaries, playerCounts);
        persistentServers = List.copyOf(persistentServersById.values());

        serversById = buildServersById(serverSummaries);
        servers = List.copyOf(serversById.values());
    }

    private static Map<String, Group> buildGroupsById(List<ModelsServerGroupSummary> summaries) {
        Map<String, Group> byId = new LinkedHashMap<>();
        for (ModelsServerGroupSummary summary : summaries) {
            String id = summary.getServerGroupId();
            Group group = GroupImpl.fromNetworkCopy(summary);
            byId.put(id, group);
        }
        return byId;
    }

    private static Map<String, Integer> countPlayersByPersistentServerId(List<ModelsServerSummary> servers) {
        Map<String, Integer> counts = new HashMap<>();
        for (ModelsServerSummary server : servers) {
            String id = server.getPersistentServerId();
            if (id == null) {
                continue;
            }
            ModelsServerSummary.StateEnum state = server.getState();
            if (state == ModelsServerSummary.StateEnum.AVAILABLE || state == ModelsServerSummary.StateEnum.INGAME) {
                counts.merge(id, server.getPlayerCount(), Integer::sum);
            }
        }
        return counts;
    }

    private static Map<String, PersistentServer> buildPersistentServersById(
            List<ModelsPersistentServerSummary> summaries, Map<String, Integer> playerCounts) {
        Map<String, PersistentServer> byId = new LinkedHashMap<>();
        for (ModelsPersistentServerSummary summary : summaries) {
            String id = summary.getPersistentServerId();
            int playerCount = playerCounts.getOrDefault(id, 0);
            PersistentServer persistentServer = PersistentServerImpl.fromNetworkCopy(summary, playerCount);
            byId.put(id, persistentServer);
        }
        return byId;
    }

    private Map<String, ServerImpl> buildServersById(List<ModelsServerSummary> summaries) {
        Map<String, ServerImpl> byId = new LinkedHashMap<>();
        for (ModelsServerSummary summary : summaries) {
            String id = summary.getServerId();
            String groupId = summary.getServerGroupId();
            String persistentServerId = summary.getPersistentServerId();
            Group group = groupsById.get(groupId);
            PersistentServer persistentServer = persistentServersById.get(persistentServerId);
            ServerImpl server = new ServerImpl(summary, group, persistentServer);
            byId.put(id, server);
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
        for (ServerImpl server : serversById.values()) {
            if (QueryFilters.matches(server, query)) {
                return server;
            }
        }
        return null;
    }

    public List<Server> listServers(@Nullable ServerQuery query) {
        if (query == null) {
            return servers;
        }
        List<Server> matching = new ArrayList<>();
        for (ServerImpl server : serversById.values()) {
            if (QueryFilters.matches(server, query)) {
                matching.add(server);
            }
        }
        sortServers(matching, query);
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

    public List<Group> listGroups(@Nullable GroupQuery query) {
        if (query == null) {
            return groups;
        }
        List<Group> matching = new ArrayList<>();
        for (Group group : groups) {
            if (QueryFilters.matches(group, query)) {
                matching.add(group);
            }
        }
        return limitResults(matching, query.getLimit());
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

    public List<PersistentServer> listPersistentServers(@Nullable PersistentServerQuery query) {
        if (query == null) {
            return persistentServers;
        }
        List<PersistentServer> matching = new ArrayList<>();
        for (PersistentServer persistentServer : persistentServers) {
            if (QueryFilters.matches(persistentServer, query)) {
                matching.add(persistentServer);
            }
        }
        return limitResults(matching, query.getLimit());
    }

    private static void sortServers(List<Server> servers, ServerQuery query) {
        String field = query.getSortBy();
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
        servers.sort("desc".equals(query.getSortOrder()) ? order.reversed() : order);
    }

    private static <T> List<T> limitResults(List<T> matches, @Nullable Integer limit) {
        if (limit == null || limit >= matches.size()) {
            return List.copyOf(matches);
        }
        return List.copyOf(matches.subList(0, limit));
    }
}
