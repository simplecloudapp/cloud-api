package app.simplecloud.api.internal.networkcopy;

import app.simplecloud.api.group.Group;
import app.simplecloud.api.group.GroupQuery;
import app.simplecloud.api.internal.model.ServerDetails;
import app.simplecloud.api.internal.model.ServerImpl;
import app.simplecloud.api.internal.model.ServerMetrics;
import app.simplecloud.api.persistentserver.PersistentServer;
import app.simplecloud.api.persistentserver.PersistentServerQuery;
import app.simplecloud.api.server.Server;
import app.simplecloud.api.server.ServerQuery;
import org.jetbrains.annotations.Nullable;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class NetworkContents {
    private static final ServerMetrics NO_METRICS = new ServerMetrics(0, 0.0, 0.0, "");

    private final long historyId;
    private final long revision;
    private final Map<String, Group> groupsById;
    private final Map<String, PersistentServer> persistentServersById;
    private final Map<String, ServerImpl> serversById;
    private final List<Group> groups;
    private final List<PersistentServer> persistentServers;
    private final List<Server> servers;

    // A stable sort uses the Controller's default order to break ties. Supply all lists in that order.
    NetworkContents(long historyId, long revision, List<ServerDetails> details, Map<String, ServerMetrics> metrics,
                    List<Group> groups, List<PersistentServer> persistentServers) {
        this.historyId = historyId;
        this.revision = revision;
        this.groups = List.copyOf(groups);
        this.persistentServers = List.copyOf(persistentServers);
        groupsById = new HashMap<>();
        for (Group group : groups) {
            groupsById.put(group.getServerGroupId(), group);
        }
        persistentServersById = new HashMap<>();
        for (PersistentServer server : persistentServers) {
            persistentServersById.put(server.getPersistentServerId(), server);
        }
        serversById = buildServersById(details, metrics);
        servers = List.copyOf(serversById.values());
    }

    private Map<String, ServerImpl> buildServersById(List<ServerDetails> servers, Map<String, ServerMetrics> metrics) {
        Map<String, ServerImpl> byId = new LinkedHashMap<>();
        for (ServerDetails details : servers) {
            Group group = groupsById.get(details.serverGroupId());
            PersistentServer persistentServer = persistentServersById.get(details.persistentServerId());
            ServerMetrics usage = metrics.getOrDefault(details.serverId(), NO_METRICS);
            ServerImpl server = new ServerImpl(details, usage, group, persistentServer);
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
