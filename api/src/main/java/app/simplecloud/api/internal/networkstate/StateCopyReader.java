package app.simplecloud.api.internal.networkstate;

import app.simplecloud.api.group.Group;
import app.simplecloud.api.group.GroupQuery;
import app.simplecloud.api.group.GroupServerType;
import app.simplecloud.api.internal.group.GroupImpl;
import app.simplecloud.api.internal.persistentserver.PersistentServerImpl;
import app.simplecloud.api.internal.server.ServerImpl;
import app.simplecloud.api.internal.web.Identifiers;
import app.simplecloud.api.persistentserver.PersistentServer;
import app.simplecloud.api.persistentserver.PersistentServerQuery;
import app.simplecloud.api.server.Server;
import app.simplecloud.api.server.ServerQuery;
import app.simplecloud.api.server.ServerState;
import build.buf.gen.simplecloud.controller.v2.StatePersistentServer;
import build.buf.gen.simplecloud.controller.v2.StateServer;
import build.buf.gen.simplecloud.controller.v2.StateServerGroup;
import build.buf.gen.simplecloud.controller.v2.StateServerMetrics;
import com.google.protobuf.ByteString;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Answers the API's reads from one copy of the network state, with the filters and order of the
 * controller's list endpoints.
 *
 * <p>Queries the controller would reject, such as an ID filter that is no UUID or an unknown state, are not answered here.
 * Callers check {@code canAnswer} and send those over HTTP, so the caller still gets the controller's error.
 */
public final class StateCopyReader {

    private static final Set<String> SERVER_SORT_FIELDS = Set.of("created_at", "updated_at", "numerical_id", "state");
    private static final Set<String> SORT_ORDERS = Set.of("asc", "desc");
    private static final Set<String> PLAYER_COUNTING_STATES = Set.of("AVAILABLE", "INGAME");
    private static final int MAX_LIST_LIMIT = 500;
    private static final Comparator<ByteString> ID_ORDER = ByteString.unsignedLexicographicalComparator();

    private final StateCopy copy;
    private final StateModelMapper mapper;

    StateCopyReader(StateCopy copy, String networkId) {
        this.copy = copy;
        this.mapper = new StateModelMapper(networkId);
    }

    public Optional<Server> findServer(String id) {
        return Optional.ofNullable(copy.servers().get(UUID.fromString(id))).map(this::buildServer);
    }

    public boolean canAnswer(@Nullable ServerQuery query) {
        if (query == null) {
            return true;
        }
        String sortOrder = query.getSortOrder() == null || query.getSortOrder().isBlank() ? "asc" : query.getSortOrder().trim();
        return !contains(query.getStates(), ServerState.UNKNOWN_STATE)
                && !contains(query.getServerGroupTypes(), GroupServerType.UNKNOWN_SERVER)
                && areUuids(query.getServerGroupIds())
                && areUuids(listOfNullable(query.getServerhostId()))
                && areUuids(listOfNullable(query.getPersistentServerId()))
                && (query.getSortBy() == null || query.getSortBy().isBlank() || SERVER_SORT_FIELDS.contains(query.getSortBy().trim()))
                && SORT_ORDERS.contains(sortOrder);
    }

    public List<Server> listServers(@Nullable ServerQuery query) {
        ServerFilter filter = ServerFilter.of(query);
        List<StateServer> servers = new ArrayList<>();
        for (StateServer server : copy.servers().values()) {
            if (filter.matches(server, findServerGroup(server), findPersistentServer(server))) {
                servers.add(server);
            }
        }
        servers.sort(buildServerOrder(query));
        return servers.stream().map(this::buildServer).toList();
    }

    public Optional<Group> findGroupById(String id) {
        return Optional.ofNullable(copy.serverGroups().get(UUID.fromString(id))).map(this::buildGroup);
    }

    public Optional<Group> findGroupByName(String name) {
        return copy.serverGroups().values().stream()
                .filter(serverGroup -> serverGroup.getName().equals(name))
                .findFirst()
                .map(this::buildGroup);
    }

    public boolean canAnswer(@Nullable GroupQuery query) {
        return query == null
                || (query.getType() != GroupServerType.UNKNOWN_SERVER && isValidLimit(query.getLimit()));
    }

    public List<Group> listGroups(@Nullable GroupQuery query) {
        Set<String> types = query == null || query.getType() == null ? Set.of() : Set.of(query.getType().name());
        Set<String> tags = query == null ? Set.of() : splitValues(listOfNullable(query.getTag()));
        List<StateServerGroup> serverGroups = new ArrayList<>();
        for (StateServerGroup serverGroup : copy.serverGroups().values()) {
            if (matchesAny(types, serverGroup.getType()) && sharesAny(tags, serverGroup.getTagsList())) {
                serverGroups.add(serverGroup);
            }
        }
        serverGroups.sort(Comparator.comparingLong(StateServerGroup::getCreatedAtMicros).reversed()
                .thenComparing(StateServerGroup::getId, ID_ORDER));
        return limit(serverGroups, query == null ? null : query.getLimit()).stream()
                .map(this::buildGroup)
                .toList();
    }

    public Optional<PersistentServer> findPersistentServerById(String id) {
        return Optional.ofNullable(copy.persistentServers().get(UUID.fromString(id))).map(this::buildPersistentServer);
    }

    public Optional<PersistentServer> findPersistentServerByName(String name) {
        return copy.persistentServers().values().stream()
                .filter(persistentServer -> persistentServer.getName().equals(name))
                .findFirst()
                .map(this::buildPersistentServer);
    }

    public boolean canAnswer(@Nullable PersistentServerQuery query) {
        return query == null
                || (areUuids(listOfNullable(query.getServerhostId())) && isValidLimit(query.getLimit()));
    }

    public List<PersistentServer> listPersistentServers(@Nullable PersistentServerQuery query) {
        Set<String> tags = query == null || query.getTags() == null ? Set.of() : splitValues(query.getTags());
        Set<UUID> serverhostIds = query == null ? Set.of() : parseUuids(listOfNullable(query.getServerhostId()));
        Boolean active = query == null ? null : query.getActive();
        List<StatePersistentServer> persistentServers = new ArrayList<>();
        for (StatePersistentServer persistentServer : copy.persistentServers().values()) {
            if (sharesAny(tags, persistentServer.getTagsList())
                    && (active == null || persistentServer.getActive() == active)
                    && matchesAny(serverhostIds, persistentServer.hasServerhostId()
                    ? StateCopy.toUuid(persistentServer.getServerhostId()) : null)) {
                persistentServers.add(persistentServer);
            }
        }
        persistentServers.sort(Comparator.comparingLong(StatePersistentServer::getCreatedAtMicros).reversed()
                .thenComparing(StatePersistentServer::getId, ID_ORDER));
        return limit(persistentServers, query == null ? null : query.getLimit()).stream()
                .map(this::buildPersistentServer)
                .toList();
    }

    private Server buildServer(StateServer server) {
        StateServerMetrics metrics = copy.metrics().get(StateCopy.toUuid(server.getId()));
        return new ServerImpl(mapper.buildServerSummary(server, findServerGroup(server), findPersistentServer(server), metrics));
    }

    private Group buildGroup(StateServerGroup serverGroup) {
        return new GroupImpl(mapper.buildServerGroupSummary(serverGroup));
    }

    private PersistentServer buildPersistentServer(StatePersistentServer persistentServer) {
        int playerCount = countPlayers(persistentServer.getId());
        return new PersistentServerImpl(mapper.buildPersistentServerSummary(persistentServer, playerCount));
    }

    private int countPlayers(ByteString persistentServerId) {
        int playerCount = 0;
        for (StateServer server : copy.servers().values()) {
            if (server.getPersistentServerId().equals(persistentServerId)
                    && PLAYER_COUNTING_STATES.contains(server.getState())) {
                StateServerMetrics metrics = copy.metrics().get(StateCopy.toUuid(server.getId()));
                playerCount += metrics == null ? 0 : metrics.getPlayerCount();
            }
        }
        return playerCount;
    }

    private @Nullable StateServerGroup findServerGroup(StateServer server) {
        return server.hasServerGroupId() ? copy.serverGroups().get(StateCopy.toUuid(server.getServerGroupId())) : null;
    }

    private @Nullable StatePersistentServer findPersistentServer(StateServer server) {
        return server.hasPersistentServerId()
                ? copy.persistentServers().get(StateCopy.toUuid(server.getPersistentServerId()))
                : null;
    }

    // The controller's order: the chosen field, then server group (servers without one last),
    // numerical ID and ID.
    private static Comparator<StateServer> buildServerOrder(@Nullable ServerQuery query) {
        Comparator<StateServer> defaultOrder = Comparator
                .comparing((StateServer server) -> server.hasServerGroupId() ? server.getServerGroupId() : null,
                        Comparator.nullsLast(ID_ORDER))
                .thenComparingInt(StateServer::getNumericalId)
                .thenComparing(StateServer::getId, ID_ORDER);
        String sortBy = query == null || query.getSortBy() == null ? "" : query.getSortBy().trim();
        Comparator<StateServer> chosenOrder = switch (sortBy) {
            case "created_at" -> Comparator.comparingLong(StateServer::getCreatedAtMicros);
            case "updated_at" -> Comparator.comparingLong(StateServer::getUpdatedAtMicros);
            case "numerical_id" -> Comparator.comparingInt(StateServer::getNumericalId);
            case "state" -> Comparator.comparing(StateServer::getState);
            default -> null;
        };
        if (chosenOrder == null) {
            return defaultOrder;
        }
        if ("desc".equals(query.getSortOrder() == null ? null : query.getSortOrder().trim())) {
            chosenOrder = chosenOrder.reversed();
        }
        return chosenOrder.thenComparing(defaultOrder);
    }

    private static <T> List<T> limit(List<T> items, @Nullable Integer limit) {
        return limit == null || items.size() <= limit ? items : items.subList(0, limit);
    }

    private static boolean contains(@Nullable Collection<?> values, Object value) {
        return values != null && values.contains(value);
    }

    private static boolean isValidLimit(@Nullable Integer limit) {
        return limit == null || (limit >= 1 && limit <= MAX_LIST_LIMIT);
    }

    private static boolean areUuids(@Nullable List<String> values) {
        return values == null || splitValues(values).stream().allMatch(Identifiers::isUuid);
    }

    private static Set<UUID> parseUuids(@Nullable List<String> values) {
        return values == null ? Set.of() : splitValues(values).stream().map(UUID::fromString).collect(Collectors.toSet());
    }

    /**
     * Returns the values the controller reads from a query parameter that joins these values with commas.
     */
    private static Set<String> splitValues(Collection<String> values) {
        return values.stream()
                .filter(value -> value != null)
                .flatMap(value -> List.of(value.split(",")).stream())
                .map(String::trim)
                .filter(value -> !value.isEmpty())
                .collect(Collectors.toSet());
    }

    private static List<String> listOfNullable(@Nullable String value) {
        return value == null ? List.of() : List.of(value);
    }

    private static <T> boolean matchesAny(Set<T> wanted, @Nullable T value) {
        return wanted.isEmpty() || wanted.contains(value);
    }

    private static boolean sharesAny(Set<String> wanted, List<String> values) {
        return wanted.isEmpty() || values.stream().anyMatch(wanted::contains);
    }

    /**
     * The filters of {@code GET /v0/servers}. A name, type or tag matches the server's group or its
     * persistent server. An empty set does not filter.
     */
    private record ServerFilter(
            Set<UUID> serverGroupIds,
            Set<String> states,
            Set<UUID> serverhostIds,
            Set<UUID> persistentServerIds,
            Set<String> types,
            Set<String> names,
            Set<String> tags,
            Set<Integer> numericalIds
    ) {

        static ServerFilter of(@Nullable ServerQuery query) {
            if (query == null) {
                return new ServerFilter(Set.of(), Set.of(), Set.of(), Set.of(), Set.of(), Set.of(), Set.of(), Set.of());
            }
            return new ServerFilter(
                    parseUuids(query.getServerGroupIds()),
                    namesOf(query.getStates(), Enum::name),
                    parseUuids(listOfNullable(query.getServerhostId())),
                    parseUuids(listOfNullable(query.getPersistentServerId())),
                    namesOf(query.getServerGroupTypes(), Enum::name),
                    query.getServerGroupNames() == null ? Set.of() : splitValues(query.getServerGroupNames()),
                    query.getServerGroupTags() == null ? Set.of() : splitValues(query.getServerGroupTags()),
                    query.getNumericalIds() == null ? Set.of() : Set.copyOf(query.getNumericalIds())
            );
        }

        boolean matches(
                StateServer server,
                @Nullable StateServerGroup serverGroup,
                @Nullable StatePersistentServer persistentServer
        ) {
            return matchesAny(serverGroupIds, server.hasServerGroupId() ? StateCopy.toUuid(server.getServerGroupId()) : null)
                    && matchesAny(states, server.getState())
                    && matchesAny(serverhostIds, server.hasServerhostId() ? StateCopy.toUuid(server.getServerhostId()) : null)
                    && matchesAny(persistentServerIds,
                    server.hasPersistentServerId() ? StateCopy.toUuid(server.getPersistentServerId()) : null)
                    && matchesBase(types, serverGroup, StateServerGroup::getType, persistentServer, StatePersistentServer::getType)
                    && matchesBase(names, serverGroup, StateServerGroup::getName, persistentServer, StatePersistentServer::getName)
                    && matchesBaseTags(serverGroup, persistentServer)
                    && matchesAny(numericalIds, server.getNumericalId());
        }

        private boolean matchesBaseTags(
                @Nullable StateServerGroup serverGroup,
                @Nullable StatePersistentServer persistentServer
        ) {
            return tags.isEmpty()
                    || (serverGroup != null && sharesAny(tags, serverGroup.getTagsList()))
                    || (persistentServer != null && sharesAny(tags, persistentServer.getTagsList()));
        }

        private static boolean matchesBase(
                Set<String> wanted,
                @Nullable StateServerGroup serverGroup,
                Function<StateServerGroup, String> serverGroupValue,
                @Nullable StatePersistentServer persistentServer,
                Function<StatePersistentServer, String> persistentServerValue
        ) {
            return wanted.isEmpty()
                    || (serverGroup != null && wanted.contains(serverGroupValue.apply(serverGroup)))
                    || (persistentServer != null && wanted.contains(persistentServerValue.apply(persistentServer)));
        }

        private static <E> Set<String> namesOf(@Nullable List<E> values, Function<E, String> nameOf) {
            return values == null ? Set.of() : values.stream().map(nameOf).collect(Collectors.toSet());
        }
    }
}
