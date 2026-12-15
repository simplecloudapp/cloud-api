package app.simplecloud.api.internal.networkcopy;

import app.simplecloud.api.group.Group;
import app.simplecloud.api.group.GroupQuery;
import app.simplecloud.api.internal.group.GroupImpl;
import app.simplecloud.api.internal.networkcopy.ListQueries.GroupListQuery;
import app.simplecloud.api.internal.networkcopy.ListQueries.PersistentServerListQuery;
import app.simplecloud.api.internal.networkcopy.ListQueries.ServerListQuery;
import app.simplecloud.api.internal.persistentserver.PersistentServerImpl;
import app.simplecloud.api.internal.server.ServerImpl;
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

public final class NetworkContents implements ReadSource {
    private final long historyId;
    private final long revision;
    private final Map<String, Group> groupsById = new LinkedHashMap<>();
    private final Map<String, PersistentServer> persistentServersById = new LinkedHashMap<>();
    private final Map<String, ServerImpl> serversById = new LinkedHashMap<>();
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
        for (ModelsServerGroupSummary summary : groupSummaries) {
            groupsById.put(summary.getServerGroupId(), GroupImpl.fromNetworkCopy(summary));
        }
        Map<String, Integer> playerCounts = countPlayersByPersistentServerId(serverSummaries);
        for (ModelsPersistentServerSummary summary : persistentServerSummaries) {
            String id = summary.getPersistentServerId();
            persistentServersById.put(id, PersistentServerImpl.fromNetworkCopy(summary, playerCounts.getOrDefault(id, 0)));
        }
        for (ModelsServerSummary summary : serverSummaries) {
            Group group = groupsById.get(summary.getServerGroupId());
            PersistentServer persistentServer = persistentServersById.get(summary.getPersistentServerId());
            serversById.put(summary.getServerId(), new ServerImpl(summary, group, persistentServer));
        }
        groups = List.copyOf(groupsById.values());
        persistentServers = List.copyOf(persistentServersById.values());
        servers = List.copyOf(serversById.values());
    }

    private static Map<String, Integer> countPlayersByPersistentServerId(List<ModelsServerSummary> servers) {
        Map<String, Integer> counts = new HashMap<>();
        for (ModelsServerSummary server : servers) {
            String id = server.getPersistentServerId();
            ModelsServerSummary.StateEnum state = server.getState();
            if (id != null && (state == ModelsServerSummary.StateEnum.AVAILABLE || state == ModelsServerSummary.StateEnum.INGAME)) {
                counts.merge(id, server.getPlayerCount(), Integer::sum);
            }
        }
        return counts;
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

    public List<Server> listServers(@Nullable ServerQuery query) {
        if (query == null) {
            return servers;
        }
        ServerListQuery listQuery = ServerListQuery.read(query);
        List<Server> matching = new ArrayList<>();
        for (ServerImpl server : serversById.values()) {
            if (listQuery.matches(server)) {
                matching.add(server);
            }
        }
        sortServers(matching, listQuery.sortField(), listQuery.sortOrder());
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
        GroupListQuery listQuery = GroupListQuery.read(query);
        List<Group> matching = new ArrayList<>();
        for (Group group : groups) {
            if (listQuery.matches(group)) {
                matching.add(group);
            }
        }
        return limitResults(matching, listQuery.limit());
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
        PersistentServerListQuery listQuery = PersistentServerListQuery.read(query);
        List<PersistentServer> matching = new ArrayList<>();
        for (PersistentServer persistentServer : persistentServers) {
            if (listQuery.matches(persistentServer)) {
                matching.add(persistentServer);
            }
        }
        return limitResults(matching, listQuery.limit());
    }

    private static void sortServers(List<Server> servers, String sortField, String sortOrder) {
        if (sortField.isEmpty()) {
            return;
        }
        boolean descending = sortOrder.equals("desc");
        Comparator<Server> ascendingComparator = (first, second) -> compareByField(sortField, first, second);
        Comparator<Server> comparator = descending ? ascendingComparator.reversed() : ascendingComparator;
        servers.sort(comparator);
    }

    private static int compareByField(String field, Server first, Server second) {
        return switch (field) {
            case "created_at" -> compareTimes(first.getCreatedAt(), second.getCreatedAt());
            case "updated_at" -> compareTimes(first.getUpdatedAt(), second.getUpdatedAt());
            case "numerical_id" -> Integer.compare(first.getNumericalId(), second.getNumericalId());
            case "state" -> first.getState().name().compareTo(second.getState().name());
            default -> throw new IllegalStateException("unchecked sort field " + field);
        };
    }

    // Parsed, because a text with fewer fraction digits can sort after one with more.
    private static int compareTimes(String first, String second) {
        Instant firstTime = Instant.parse(first);
        Instant secondTime = Instant.parse(second);
        return firstTime.compareTo(secondTime);
    }

    private static <T> List<T> limitResults(List<T> matches, @Nullable Integer limit) {
        if (limit == null || limit >= matches.size()) {
            return List.copyOf(matches);
        }
        return List.copyOf(matches.subList(0, limit));
    }
}
