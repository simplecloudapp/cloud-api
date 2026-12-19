package app.simplecloud.api.internal.networkcopy;

import app.simplecloud.api.server.ServerState;

import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;

/**
 * The network's servers, server groups and persistent servers at one revision, as plugins receive them. A copy never
 * changes: each batch and each pulse makes a new one, so every read sees one coherent revision, and objects returned
 * earlier stay as they were.
 */
public final class NetworkCopy {

    private static final Comparator<ServerItem> SERVER_DEFAULT_ORDER = Comparator
            .comparing(ServerItem::serverGroupId, Comparator.nullsLast(Comparator.naturalOrder()))
            .thenComparingInt(ServerItem::numericalId)
            .thenComparing(ServerItem::id);
    private static final Comparator<GroupItem> GROUP_DEFAULT_ORDER = Comparator
            .comparingLong(GroupItem::createdAtMicros).reversed()
            .thenComparing(GroupItem::id);
    private static final Comparator<PersistentServerItem> PERSISTENT_SERVER_DEFAULT_ORDER = Comparator
            .comparingLong(PersistentServerItem::createdAtMicros).reversed()
            .thenComparing(PersistentServerItem::id);

    private final String networkId;
    private final StateRevision revision;
    private final Map<String, ServerItem> serverItems;
    private final Map<String, GroupItem> groupItems;
    private final Map<String, PersistentServerItem> persistentServerItems;
    private final Map<String, ServerMetrics> metrics;
    private final long checksum;
    // What plugins receive, each in the Controller's default order.
    private final Map<String, CopiedGroup> groups;
    private final Map<String, CopiedPersistentServer> persistentServers;
    private final Map<String, CopiedServer> servers;

    private NetworkCopy(
            String networkId,
            StateRevision revision,
            Map<String, ServerItem> serverItems,
            Map<String, GroupItem> groupItems,
            Map<String, PersistentServerItem> persistentServerItems,
            Map<String, ServerMetrics> metrics
    ) {
        this.networkId = networkId;
        this.revision = revision;
        this.serverItems = serverItems;
        this.groupItems = groupItems;
        this.persistentServerItems = persistentServerItems;
        this.metrics = metrics;
        this.checksum = computeChecksum(serverItems, groupItems, persistentServerItems);
        this.groups = createGroups(groupItems);
        Map<String, Integer> playerCounts = countPlayersByPersistentServer(serverItems, metrics);
        this.persistentServers = createPersistentServers(persistentServerItems, playerCounts);
        this.servers = createServers(networkId, serverItems, metrics, groups, persistentServers);
    }

    static NetworkCopy of(String networkId, Snapshot snapshot) {
        return new NetworkCopy(
                networkId,
                snapshot.revision(),
                byId(snapshot.servers(), ServerItem::id),
                byId(snapshot.groups(), GroupItem::id),
                byId(snapshot.persistentServers(), PersistentServerItem::id),
                byId(snapshot.metrics(), ServerMetrics::serverId)
        );
    }

    NetworkCopy withBatch(Batch batch) {
        return new NetworkCopy(
                networkId,
                batch.revision(),
                applyChanges(serverItems, batch.servers(), batch.deletedServerIds(), ServerItem::id),
                applyChanges(groupItems, batch.groups(), batch.deletedGroupIds(), GroupItem::id),
                applyChanges(persistentServerItems, batch.persistentServers(), batch.deletedPersistentServerIds(),
                        PersistentServerItem::id),
                metrics
        );
    }

    /**
     * Returns a copy with the fresh metrics of a pulse. Servers without fresh metrics have none, as over HTTP.
     */
    NetworkCopy withMetrics(List<ServerMetrics> freshMetrics) {
        return new NetworkCopy(
                networkId,
                revision,
                serverItems,
                groupItems,
                persistentServerItems,
                byId(freshMetrics, ServerMetrics::serverId)
        );
    }

    StateRevision revision() {
        return revision;
    }

    long checksum() {
        return checksum;
    }

    /**
     * Whether this copy shows the change at {@code changeRevision}. Revision numbers of two histories say nothing
     * about each other, so a change of another history counts as shown: either it predates this copy's history, or
     * the Controller has moved on to that history and the copy reloads soon.
     */
    boolean shows(StateRevision changeRevision) {
        return !revision.isSameHistory(changeRevision) || revision.includes(changeRevision);
    }

    public Optional<CopiedServer> findServer(String id) {
        return Optional.ofNullable(servers.get(id));
    }

    /**
     * @return the servers in the Controller's default order: by group id with persistent servers' servers last,
     *         then by numerical id, then by id
     */
    public Collection<CopiedServer> servers() {
        return servers.values();
    }

    public Optional<CopiedGroup> findGroup(String id) {
        return Optional.ofNullable(groups.get(id));
    }

    /**
     * @return the groups in the Controller's default order: newest first, then by id
     */
    public Collection<CopiedGroup> groups() {
        return groups.values();
    }

    public Optional<CopiedPersistentServer> findPersistentServer(String id) {
        return Optional.ofNullable(persistentServers.get(id));
    }

    /**
     * @return the persistent servers in the Controller's default order: newest first, then by id
     */
    public Collection<CopiedPersistentServer> persistentServers() {
        return persistentServers.values();
    }

    /**
     * Sums the player counts as the HTTP API does: only servers that are available or in game and report fresh
     * metrics count.
     */
    private static Map<String, Integer> countPlayersByPersistentServer(
            Map<String, ServerItem> serverItems,
            Map<String, ServerMetrics> metrics
    ) {
        Map<String, Integer> playerCounts = new HashMap<>();
        for (ServerItem server : serverItems.values()) {
            ServerMetrics serverMetrics = metrics.get(server.id());
            if (server.persistentServerId() == null || serverMetrics == null) {
                continue;
            }
            if (server.state() != ServerState.AVAILABLE && server.state() != ServerState.INGAME) {
                continue;
            }
            playerCounts.merge(server.persistentServerId(), serverMetrics.playerCount(), NetworkCopy::addCapped);
        }
        return playerCounts;
    }

    private static Map<String, CopiedServer> createServers(
            String networkId,
            Map<String, ServerItem> serverItems,
            Map<String, ServerMetrics> metrics,
            Map<String, CopiedGroup> groups,
            Map<String, CopiedPersistentServer> persistentServers
    ) {
        Map<String, CopiedServer> created = new LinkedHashMap<>();
        serverItems.values().stream().sorted(SERVER_DEFAULT_ORDER).forEach(item -> created.put(item.id(),
                new CopiedServer(
                        item,
                        networkId,
                        metrics.get(item.id()),
                        item.serverGroupId() == null ? null : groups.get(item.serverGroupId()),
                        item.persistentServerId() == null ? null : persistentServers.get(item.persistentServerId())
                )));
        return Collections.unmodifiableMap(created);
    }

    private static Map<String, CopiedGroup> createGroups(Map<String, GroupItem> groupItems) {
        Map<String, CopiedGroup> created = new LinkedHashMap<>();
        groupItems.values().stream().sorted(GROUP_DEFAULT_ORDER)
                .forEach(item -> created.put(item.id(), new CopiedGroup(item)));
        return Collections.unmodifiableMap(created);
    }

    private static Map<String, CopiedPersistentServer> createPersistentServers(
            Map<String, PersistentServerItem> persistentServerItems,
            Map<String, Integer> playerCounts
    ) {
        Map<String, CopiedPersistentServer> created = new LinkedHashMap<>();
        persistentServerItems.values().stream().sorted(PERSISTENT_SERVER_DEFAULT_ORDER).forEach(item -> created.put(
                item.id(), new CopiedPersistentServer(item, playerCounts.getOrDefault(item.id(), 0))));
        return Collections.unmodifiableMap(created);
    }

    private static long computeChecksum(
            Map<String, ServerItem> serverItems,
            Map<String, GroupItem> groupItems,
            Map<String, PersistentServerItem> persistentServerItems
    ) {
        long checksum = 0;
        for (ServerItem server : serverItems.values()) {
            checksum ^= server.contentHash();
        }
        for (GroupItem group : groupItems.values()) {
            checksum ^= group.contentHash();
        }
        for (PersistentServerItem persistentServer : persistentServerItems.values()) {
            checksum ^= persistentServer.contentHash();
        }
        return checksum;
    }

    private static <T> Map<String, T> applyChanges(
            Map<String, T> items,
            List<T> changedItems,
            List<String> deletedIds,
            Function<T, String> idOf
    ) {
        Map<String, T> changed = new HashMap<>(items);
        deletedIds.forEach(changed::remove);
        changedItems.forEach(item -> changed.put(idOf.apply(item), item));
        return Collections.unmodifiableMap(changed);
    }

    private static <T> Map<String, T> byId(List<T> items, Function<T, String> idOf) {
        Map<String, T> byId = new HashMap<>();
        items.forEach(item -> byId.put(idOf.apply(item), item));
        return Collections.unmodifiableMap(byId);
    }

    private static int addCapped(int first, int second) {
        return (int) Math.min((long) first + second, Integer.MAX_VALUE);
    }
}
