package app.simplecloud.api.internal.networkcopy;

import app.simplecloud.api.group.GroupQuery;
import app.simplecloud.api.internal.networkcopy.ListFilters.GroupFilter;
import app.simplecloud.api.internal.networkcopy.ListFilters.PersistentServerFilter;
import app.simplecloud.api.internal.networkcopy.ListFilters.ServerFilter;
import app.simplecloud.api.internal.web.ApiErrors;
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
import java.util.Set;

/**
 * The servers, groups and persistent servers of one network at one revision,
 * as the controller's list routes return them, except that servers show no heap usage. Its lists never change, and
 * nothing may change the summaries in them: contents built later hold the same objects.
 */
public final class NetworkContents {
    private static final Set<String> SERVER_SORT_FIELDS = Set.of("created_at", "updated_at", "numerical_id", "state");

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
     * The lists must be in the controller's default order.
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
     * Exact match on the id text, as the HTTP path does.
     */
    public @Nullable ModelsServerSummary findServerSummaryById(String id) {
        return serverSummariesById.get(id);
    }

    /**
     * The servers that match, in the order the controller's list route returns them.
     *
     * @throws app.simplecloud.api.CloudApiException with reason {@code INVALID_REQUEST} for a filter the controller's
     *                                               list route refuses, an unknown sort field or a sort order other
     *                                               than asc or desc
     */
    public List<ModelsServerSummary> listServerSummaries(@Nullable ServerQuery query) {
        if (query == null) {
            return serverSummaries;
        }
        ServerFilter filter = ServerFilter.read(query);
        String sortField = trimOrEmpty(query.getSortBy());
        String sortOrder = trimOrEmpty(query.getSortOrder());
        refuseUnknownSort(sortField, sortOrder);
        List<ModelsServerSummary> matching = new ArrayList<>();
        for (ModelsServerSummary serverSummary : serverSummaries) {
            if (filter.matches(serverSummary)) {
                matching.add(serverSummary);
            }
        }
        sortAsAsked(matching, sortField, sortOrder);
        return List.copyOf(matching);
    }

    public @Nullable ModelsServerGroupSummary findGroupSummaryById(String id) {
        return groupSummariesById.get(id);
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
     * Filters by type, tag and limit. Sort field and sort order are ignored, as the HTTP path ignores them.
     *
     * @throws app.simplecloud.api.CloudApiException with reason {@code INVALID_REQUEST} for an unknown type or a limit
     *                                               outside 1 to 500
     */
    public List<ModelsServerGroupSummary> listGroupSummaries(@Nullable GroupQuery query) {
        if (query == null) {
            return groupSummaries;
        }
        GroupFilter filter = GroupFilter.read(query);
        List<ModelsServerGroupSummary> matching = new ArrayList<>();
        for (ModelsServerGroupSummary groupSummary : groupSummaries) {
            if (filter.matches(groupSummary)) {
                matching.add(groupSummary);
            }
        }
        int keptCount = countUpToLimit(matching.size(), filter.limit());
        List<ModelsServerGroupSummary> kept = matching.subList(0, keptCount);
        return List.copyOf(kept);
    }

    public @Nullable ModelsPersistentServerSummary findPersistentServerSummaryById(String id) {
        return persistentServerSummariesById.get(id);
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
     * Filters by tags, active, serverhost id and limit.
     *
     * @throws app.simplecloud.api.CloudApiException with reason {@code INVALID_REQUEST} for a serverhost id that is no
     *                                               UUID or a limit outside 1 to 500
     */
    public List<ModelsPersistentServerSummary> listPersistentServerSummaries(@Nullable PersistentServerQuery query) {
        if (query == null) {
            return persistentServerSummaries;
        }
        PersistentServerFilter filter = PersistentServerFilter.read(query);
        List<ModelsPersistentServerSummary> matching = new ArrayList<>();
        for (ModelsPersistentServerSummary persistentServerSummary : persistentServerSummaries) {
            if (filter.matches(persistentServerSummary)) {
                matching.add(persistentServerSummary);
            }
        }
        int keptCount = countUpToLimit(matching.size(), filter.limit());
        List<ModelsPersistentServerSummary> kept = matching.subList(0, keptCount);
        return List.copyOf(kept);
    }

    private static void refuseUnknownSort(String sortField, String sortOrder) {
        boolean knownField = sortField.isEmpty() || SERVER_SORT_FIELDS.contains(sortField);
        if (!knownField) {
            throw ApiErrors.invalidRequest("invalid sort_by field; valid options: created_at, updated_at, numerical_id, state");
        }
        boolean knownOrder = sortOrder.isEmpty() || sortOrder.equals("asc") || sortOrder.equals("desc");
        if (!knownOrder) {
            throw ApiErrors.invalidRequest("sort_order must be asc or desc");
        }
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

    private static String trimOrEmpty(@Nullable String value) {
        if (value == null) {
            return "";
        }
        return ListFilters.trimSpaceAsGo(value);
    }

    private static String getStateName(ModelsServerSummary serverSummary) {
        return serverSummary.getState().getValue();
    }
}
