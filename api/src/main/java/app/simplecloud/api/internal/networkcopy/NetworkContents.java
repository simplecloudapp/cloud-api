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

/**
 * The servers, groups and persistent servers of one network at one revision. Servers show no heap usage, and no
 * nested group or persistent server: those are found by id. Its lists never change, and nothing may change the
 * summaries in them: contents built later hold the same objects.
 *
 * <p>The list reads take queries that {@link app.simplecloud.api.internal.QueryChecks} accepted.
 */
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

    /**
     * The lists must be in the default order. Servers are ordered by group id, then numerical id, then id; servers
     * without a group come last. Groups and persistent servers are ordered newest first, then by id.
     */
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

    /**
     * The number of the snapshot load that the copy behind these contents came from.
     */
    long loadNumber() {
        return loadNumber;
    }

    /**
     * Matches the exact id text only, so an id in upper case finds nothing.
     */
    public @Nullable ModelsServerSummary findServerSummaryById(String id) {
        return serverSummariesById.get(id);
    }

    /**
     * The servers that match, in the default order, or sorted by the asked field with ties in the default order.
     */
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
        sortAsAsked(matching, listQuery.sortField(), listQuery.sortOrder());
        return List.copyOf(matching);
    }

    public @Nullable ModelsServerGroupSummary findGroupSummaryById(String id) {
        return groupSummariesById.get(id);
    }

    /**
     * Null for a server of a persistent server, and for a server whose group this copy lacks.
     */
    public @Nullable ModelsServerGroupSummary findGroupSummaryOfServer(ModelsServerSummary serverSummary) {
        String groupId = serverSummary.getServerGroupId();
        return groupId == null ? null : groupSummariesById.get(groupId);
    }

    /**
     * The first group with this name in list order.
     */
    public @Nullable ModelsServerGroupSummary findGroupSummaryByName(String name) {
        for (ModelsServerGroupSummary groupSummary : groupSummaries) {
            if (name.equals(groupSummary.getName())) {
                return groupSummary;
            }
        }
        return null;
    }

    /**
     * The groups that match the type and the tag, in the default order, up to the limit. The query's sort field and
     * sort order have no effect.
     */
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
        int keptCount = countUpToLimit(matching.size(), listQuery.limit());
        List<ModelsServerGroupSummary> kept = matching.subList(0, keptCount);
        return List.copyOf(kept);
    }

    public @Nullable ModelsPersistentServerSummary findPersistentServerSummaryById(String id) {
        return persistentServerSummariesById.get(id);
    }

    /**
     * Null for a server of a group, and for a server whose persistent server this copy lacks.
     */
    public @Nullable ModelsPersistentServerSummary findPersistentServerSummaryOfServer(ModelsServerSummary serverSummary) {
        String persistentServerId = serverSummary.getPersistentServerId();
        return persistentServerId == null ? null : persistentServerSummariesById.get(persistentServerId);
    }

    /**
     * The first persistent server with this name in list order.
     */
    public @Nullable ModelsPersistentServerSummary findPersistentServerSummaryByName(String name) {
        for (ModelsPersistentServerSummary persistentServerSummary : persistentServerSummaries) {
            if (name.equals(persistentServerSummary.getName())) {
                return persistentServerSummary;
            }
        }
        return null;
    }

    /**
     * The persistent servers that match the tags, the active flag and the serverhost id, in the default order, up to
     * the limit.
     */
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
        int keptCount = countUpToLimit(matching.size(), listQuery.limit());
        List<ModelsPersistentServerSummary> kept = matching.subList(0, keptCount);
        return List.copyOf(kept);
    }

    // A stable sort, so servers that compare equal keep the default order, also when descending.
    private static void sortAsAsked(List<ModelsServerSummary> serverSummaries, String sortField, String sortOrder) {
        if (sortField.isEmpty()) {
            return;
        }
        boolean descending = sortOrder.equals("desc");
        Comparator<ModelsServerSummary> ascendingComparator = (first, second) -> compareByField(sortField, first, second);
        Comparator<ModelsServerSummary> askedComparator = descending ? ascendingComparator.reversed() : ascendingComparator;
        serverSummaries.sort(askedComparator);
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

    private static int countUpToLimit(int matchingCount, @Nullable Integer limit) {
        if (limit == null) {
            return matchingCount;
        }
        return Math.min(limit, matchingCount);
    }

    private static String getStateName(ModelsServerSummary serverSummary) {
        return serverSummary.getState().getValue();
    }
}
