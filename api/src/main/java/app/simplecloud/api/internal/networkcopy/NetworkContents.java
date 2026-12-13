package app.simplecloud.api.internal.networkcopy;

import app.simplecloud.api.group.GroupQuery;
import app.simplecloud.api.internal.networkcopy.ListQueries.GroupListQuery;
import app.simplecloud.api.internal.networkcopy.ListQueries.PersistentServerListQuery;
import app.simplecloud.api.internal.networkcopy.ListQueries.ServerListQuery;
import app.simplecloud.api.persistentserver.PersistentServerQuery;
import app.simplecloud.api.server.ServerQuery;
import app.simplecloud.api.web.models.ModelsPersistentServerSummary;
import app.simplecloud.api.web.models.ModelsServerGroupSummary;
import app.simplecloud.api.web.models.ModelsServerSummary;
import org.jetbrains.annotations.Nullable;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

// Summaries are shared across reads. Copy them before passing them to a plugin.
public final class NetworkContents {
    private final long historyId;
    private final long revision;
    private final long loadNumber;
    private final List<ModelsServerSummary> serverSummaries;
    private final List<ModelsServerGroupSummary> groupSummaries;
    private final List<ModelsPersistentServerSummary> persistentServerSummaries;
    private final Map<String, ModelsServerSummary> serverSummariesById = new HashMap<>();
    private final Map<String, ModelsServerGroupSummary> groupSummariesById = new HashMap<>();
    private final Map<String, ModelsPersistentServerSummary> persistentServerSummariesById = new HashMap<>();

    // A stable sort uses the Controller's default order to break ties. Supply all lists in that order.
    NetworkContents(long historyId,
                    long revision,
                    long loadNumber,
                    List<ModelsServerSummary> serverSummaries,
                    List<ModelsServerGroupSummary> groupSummaries,
                    List<ModelsPersistentServerSummary> persistentServerSummaries) {
        this.historyId = historyId;
        this.revision = revision;
        this.loadNumber = loadNumber;
        this.serverSummaries = List.copyOf(serverSummaries);
        this.groupSummaries = List.copyOf(groupSummaries);
        this.persistentServerSummaries = List.copyOf(persistentServerSummaries);
        for (ModelsServerSummary serverSummary : serverSummaries) {
            serverSummariesById.put(serverSummary.getServerId(), serverSummary);
        }
        for (ModelsServerGroupSummary groupSummary : groupSummaries) {
            groupSummariesById.put(groupSummary.getServerGroupId(), groupSummary);
        }
        for (ModelsPersistentServerSummary persistentServerSummary : persistentServerSummaries) {
            persistentServerSummariesById.put(persistentServerSummary.getPersistentServerId(), persistentServerSummary);
        }
    }

    public long historyId() {
        return historyId;
    }

    public long revision() {
        return revision;
    }

    long loadNumber() {
        return loadNumber;
    }

    public @Nullable ModelsServerSummary findServerSummaryById(String id) {
        return serverSummariesById.get(id);
    }

    public List<ModelsServerSummary> listServerSummaries(@Nullable ServerQuery query) {
        if (query == null) {
            return serverSummaries;
        }
        ServerListQuery listQuery = ServerListQuery.read(query);
        List<ModelsServerSummary> matching = new ArrayList<>();
        for (ModelsServerSummary serverSummary : serverSummaries) {
            ModelsServerGroupSummary groupSummary = findGroupSummaryOfServer(serverSummary);
            ModelsPersistentServerSummary persistentServerSummary = findPersistentServerSummaryOfServer(serverSummary);
            if (listQuery.matches(serverSummary, groupSummary, persistentServerSummary)) {
                matching.add(serverSummary);
            }
        }
        sortServers(matching, listQuery.sortField(), listQuery.sortOrder());
        return List.copyOf(matching);
    }

    public @Nullable ModelsServerGroupSummary findGroupSummaryById(String id) {
        return groupSummariesById.get(id);
    }

    public @Nullable ModelsServerGroupSummary findGroupSummaryOfServer(ModelsServerSummary serverSummary) {
        String groupId = serverSummary.getServerGroupId();
        return groupId == null ? null : groupSummariesById.get(groupId);
    }

    public @Nullable ModelsServerGroupSummary findGroupSummaryByName(String name) {
        for (ModelsServerGroupSummary groupSummary : groupSummaries) {
            if (name.equals(groupSummary.getName())) {
                return groupSummary;
            }
        }
        return null;
    }

    public List<ModelsServerGroupSummary> listGroupSummaries(@Nullable GroupQuery query) {
        if (query == null) {
            return groupSummaries;
        }
        GroupListQuery listQuery = GroupListQuery.read(query);
        List<ModelsServerGroupSummary> matching = new ArrayList<>();
        for (ModelsServerGroupSummary groupSummary : groupSummaries) {
            if (listQuery.matches(groupSummary)) {
                matching.add(groupSummary);
            }
        }
        return limitResults(matching, listQuery.limit());
    }

    public @Nullable ModelsPersistentServerSummary findPersistentServerSummaryById(String id) {
        return persistentServerSummariesById.get(id);
    }

    public @Nullable ModelsPersistentServerSummary findPersistentServerSummaryOfServer(ModelsServerSummary serverSummary) {
        String persistentServerId = serverSummary.getPersistentServerId();
        return persistentServerId == null ? null : persistentServerSummariesById.get(persistentServerId);
    }

    public @Nullable ModelsPersistentServerSummary findPersistentServerSummaryByName(String name) {
        for (ModelsPersistentServerSummary persistentServerSummary : persistentServerSummaries) {
            if (name.equals(persistentServerSummary.getName())) {
                return persistentServerSummary;
            }
        }
        return null;
    }

    public List<ModelsPersistentServerSummary> listPersistentServerSummaries(@Nullable PersistentServerQuery query) {
        if (query == null) {
            return persistentServerSummaries;
        }
        PersistentServerListQuery listQuery = PersistentServerListQuery.read(query);
        List<ModelsPersistentServerSummary> matching = new ArrayList<>();
        for (ModelsPersistentServerSummary persistentServerSummary : persistentServerSummaries) {
            if (listQuery.matches(persistentServerSummary)) {
                matching.add(persistentServerSummary);
            }
        }
        return limitResults(matching, listQuery.limit());
    }

    private static void sortServers(List<ModelsServerSummary> serverSummaries, String sortField, String sortOrder) {
        if (sortField.isEmpty()) {
            return;
        }
        boolean descending = sortOrder.equals("desc");
        Comparator<ModelsServerSummary> ascendingComparator = (first, second) -> compareByField(sortField, first, second);
        Comparator<ModelsServerSummary> comparator = descending ? ascendingComparator.reversed() : ascendingComparator;
        serverSummaries.sort(comparator);
    }

    private static int compareByField(String field, ModelsServerSummary first, ModelsServerSummary second) {
        return switch (field) {
            case "created_at" -> compareTimes(first.getCreatedAt(), second.getCreatedAt());
            case "updated_at" -> compareTimes(first.getUpdatedAt(), second.getUpdatedAt());
            case "numerical_id" -> Integer.compare(first.getNumericalId(), second.getNumericalId());
            case "state" -> getStateName(first).compareTo(getStateName(second));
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

    private static String getStateName(ModelsServerSummary serverSummary) {
        return serverSummary.getState().getValue();
    }
}
