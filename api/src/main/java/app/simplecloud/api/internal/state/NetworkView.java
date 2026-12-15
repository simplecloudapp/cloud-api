package app.simplecloud.api.internal.state;

import app.simplecloud.api.group.Group;
import app.simplecloud.api.group.GroupQuery;
import app.simplecloud.api.group.GroupServerType;
import app.simplecloud.api.internal.web.Identifiers;
import app.simplecloud.api.persistentserver.PersistentServer;
import app.simplecloud.api.persistentserver.PersistentServerQuery;
import app.simplecloud.api.server.Server;
import app.simplecloud.api.server.ServerQuery;
import app.simplecloud.api.server.ServerState;
import build.buf.gen.simplecloud.controller.v2.*;
import com.google.protobuf.ByteString;
import org.jetbrains.annotations.Nullable;

import java.util.*;

import static app.simplecloud.api.internal.state.StateModels.id;

public final class NetworkView {
    private static final Comparator<ByteString> UUID_ORDER = ByteString.unsignedLexicographicalComparator();
    private static final Comparator<StateServer> SERVER_ORDER = Comparator
            .comparing((StateServer s) -> s.hasServerGroupId() ? s.getServerGroupId() : null,
                    Comparator.nullsLast(UUID_ORDER))
            .thenComparingInt(StateServer::getNumericalId)
            .thenComparing(StateServer::getId, UUID_ORDER);

    private final String networkId;
    private final NetworkCopy copy;

    NetworkView(String networkId, NetworkCopy copy) {
        this.networkId = networkId;
        this.copy = copy;
    }

    public Group findGroupById(String id) {
        StateServerGroup row = copy.groups().get(id);
        return row == null ? null : StateModels.group(row);
    }

    public Group findGroupByName(String name) {
        for (var row : copy.groups().values()) {
            if (row.getName().equals(name)) return StateModels.group(row);
        }
        return null;
    }

    public List<Group> listGroups(@Nullable GroupQuery query) {
        GroupQuery filters = query == null ? GroupQuery.create() : query;
        if (filters.getType() == GroupServerType.UNKNOWN_SERVER) throw new IllegalArgumentException("Invalid group type");
        List<String> tags = split(filters.getTag());
        return copy.groups().values().stream()
                .filter(row -> filters.getType() == null || filters.getType().name().equals(row.getType()))
                .filter(row -> tags.isEmpty() || !Collections.disjoint(tags, row.getTagsList()))
                .sorted(Comparator.comparingLong(StateServerGroup::getCreatedAtMicros).reversed()
                        .thenComparing(StateServerGroup::getId, UUID_ORDER))
                .limit(limit(filters.getLimit()))
                .map(StateModels::group)
                .toList();
    }

    public PersistentServer findPersistentServerById(String id) {
        StatePersistentServer row = copy.persistentServers().get(id);
        return row == null ? null : StateModels.persistentServer(row, playerCounts().getOrDefault(id, 0));
    }

    public PersistentServer findPersistentServerByName(String name) {
        for (var row : copy.persistentServers().values()) {
            if (row.getName().equals(name)) return findPersistentServerById(id(row.getId()));
        }
        return null;
    }

    public List<PersistentServer> listPersistentServers(@Nullable PersistentServerQuery query) {
        PersistentServerQuery filters = query == null ? PersistentServerQuery.create() : query;
        List<String> hosts = ids(filters.getServerhostId());
        List<String> tags = splitList(filters.getTags());
        Map<String, Integer> counts = playerCounts();
        return copy.persistentServers().values().stream()
                .filter(row -> filters.getActive() == null || filters.getActive() == row.getActive())
                .filter(row -> matchesId(hosts, row.getServerhostId()))
                .filter(row -> tags.isEmpty() || !Collections.disjoint(tags, row.getTagsList()))
                .sorted(Comparator.comparingLong(StatePersistentServer::getCreatedAtMicros).reversed()
                        .thenComparing(StatePersistentServer::getId, UUID_ORDER))
                .limit(limit(filters.getLimit()))
                .map(row -> StateModels.persistentServer(row, counts.getOrDefault(id(row.getId()), 0)))
                .toList();
    }

    private Map<String, Integer> playerCounts() {
        Map<String, Integer> counts = new HashMap<>();
        for (var entry : copy.metrics().entrySet()) {
            StateServer server = copy.servers().get(entry.getKey());
            if (server == null || !server.hasPersistentServerId()) continue;
            if (server.getState().equals("AVAILABLE") || server.getState().equals("INGAME")) {
                counts.merge(id(server.getPersistentServerId()), entry.getValue().getPlayerCount(), Integer::sum);
            }
        }
        return counts;
    }

    public Server findServerById(String id) {
        StateServer row = copy.servers().get(id);
        return row == null ? null : server(row);
    }

    public List<Server> listServers(@Nullable ServerQuery query) {
        ServerQuery filters = query == null ? ServerQuery.create() : query;
        List<String> groups = ids(join(filters.getServerGroupIds()));
        List<String> hosts = ids(filters.getServerhostId());
        List<String> persistent = ids(filters.getPersistentServerId());
        ParentFilter parents = new ParentFilter(splitList(filters.getServerGroupNames()),
                splitList(filters.getServerGroupTags()), filters.getServerGroupTypes());
        List<ServerState> states = filters.getStates();
        if (states != null && states.contains(ServerState.UNKNOWN_STATE)) {
            throw new IllegalArgumentException("Invalid server state");
        }

        List<StateServer> matches = new ArrayList<>();
        for (StateServer row : copy.servers().values()) {
            if (!matchesId(groups, row.getServerGroupId()) || !matchesId(hosts, row.getServerhostId())
                    || !matchesId(persistent, row.getPersistentServerId())) continue;
            if (!matches(states, ServerState.valueOf(row.getState()))) continue;
            if (!matches(filters.getNumericalIds(), row.getNumericalId())) continue;
            if (row.hasServerGroupId()) {
                var group = copy.groups().get(id(row.getServerGroupId()));
                if (!parents.accepts(group.getName(), group.getType(), group.getTagsList())) continue;
            } else {
                var server = copy.persistentServers().get(id(row.getPersistentServerId()));
                if (!parents.accepts(server.getName(), server.getType(), server.getTagsList())) continue;
            }
            matches.add(row);
        }
        matches.sort(serverOrder(filters));
        return matches.stream().map(this::server).toList();
    }

    private record ParentFilter(List<String> names, List<String> tags, List<GroupServerType> types) {
        ParentFilter {
            if (types != null && types.contains(GroupServerType.UNKNOWN_SERVER)) {
                throw new IllegalArgumentException("Invalid server type");
            }
        }

        boolean accepts(String name, String type, List<String> rowTags) {
            return matches(names, name) && matches(types, GroupServerType.valueOf(type))
                    && (tags.isEmpty() || !Collections.disjoint(tags, rowTags));
        }
    }

    private Server server(StateServer row) {
        StateServerMetrics metrics = copy.metrics().getOrDefault(id(row.getId()), StateServerMetrics.getDefaultInstance());
        StateServerGroup group = row.hasServerGroupId() ? copy.groups().get(id(row.getServerGroupId())) : null;
        StatePersistentServer persistent = row.hasPersistentServerId()
                ? copy.persistentServers().get(id(row.getPersistentServerId())) : null;
        return StateModels.server(networkId, row, metrics, group, persistent);
    }

    private static Comparator<StateServer> serverOrder(ServerQuery query) {
        String order = Objects.toString(query.getSortOrder(), "").strip();
        if (!order.isEmpty() && !order.equals("asc") && !order.equals("desc")) {
            throw new IllegalArgumentException("Invalid server sort order");
        }
        String field = Objects.toString(query.getSortBy(), "").strip();
        if (field.isEmpty()) return SERVER_ORDER;
        Comparator<StateServer> primary = switch (field) {
            case "created_at" -> Comparator.comparingLong(StateServer::getCreatedAtMicros);
            case "updated_at" -> Comparator.comparingLong(StateServer::getUpdatedAtMicros);
            case "numerical_id" -> Comparator.comparingInt(StateServer::getNumericalId);
            case "state" -> Comparator.comparing(StateServer::getState);
            default -> throw new IllegalArgumentException("Invalid server sort field");
        };
        if (order.equals("desc")) primary = primary.reversed();
        return primary.thenComparing(SERVER_ORDER);
    }

    private static long limit(Integer limit) {
        if (limit == null) return Long.MAX_VALUE;
        if (limit < 1 || limit > 500) throw new IllegalArgumentException("Invalid list limit");
        return limit;
    }

    private static <T> boolean matches(List<T> filter, T value) {
        return filter == null || filter.isEmpty() || filter.contains(value);
    }

    private static boolean matchesId(List<String> filter, ByteString value) {
        return filter.isEmpty() || !value.isEmpty() && filter.contains(id(value));
    }

    private static List<String> ids(String filter) {
        List<String> ids = split(filter == null ? null : filter.toLowerCase(Locale.ROOT));
        for (String id : ids) {
            if (!Identifiers.isUuid(id)) throw new IllegalArgumentException("Invalid ID filter");
        }
        return ids;
    }

    private static String join(List<String> values) {
        return values == null ? null : String.join(",", values);
    }

    private static List<String> splitList(List<String> values) {
        return split(join(values));
    }

    private static List<String> split(String filter) {
        if (filter == null) return List.of();
        return Arrays.stream(filter.split(",")).map(String::strip).filter(s -> !s.isEmpty()).toList();
    }
}
