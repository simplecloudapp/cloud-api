package app.simplecloud.api.internal.networkcopy;

import app.simplecloud.api.group.Group;
import app.simplecloud.api.internal.model.PersistentServerImpl;
import app.simplecloud.api.internal.model.ServerDetails;
import app.simplecloud.api.internal.model.ServerMetrics;
import app.simplecloud.api.internal.model.ServerSettings;
import app.simplecloud.api.persistentserver.PersistentServer;
import app.simplecloud.api.server.ServerState;
import build.buf.gen.simplecloud.controller.v2.NetworkState;
import build.buf.gen.simplecloud.controller.v2.StateBatch;
import build.buf.gen.simplecloud.controller.v2.StatePersistentServer;
import build.buf.gen.simplecloud.controller.v2.StateServer;
import build.buf.gen.simplecloud.controller.v2.StateServerGroup;
import build.buf.gen.simplecloud.controller.v2.StateServerMetrics;
import com.google.protobuf.ByteString;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static app.simplecloud.api.internal.networkcopy.NetworkStateMapper.toUuidText;

final class IndexedNetworkState {
    private final String networkId;
    private final long historyId;
    private final long revision;
    private final Map<String, ServerItem> serverItemsById;
    private final Map<String, GroupItem> groupItemsById;
    private final Map<String, PersistentServerItem> persistentServerItemsById;
    private final Map<String, ServerMetrics> metricsByServerId;

    private record ServerItem(ServerDetails details, long contentHash) {
    }

    private record GroupItem(Group group, long createdAtMicros, long contentHash) {
    }

    private record PersistentServerItem(String id, ServerSettings settings, @Nullable String serverhostId,
                                        long createdAtMicros, long contentHash) {
    }

    private IndexedNetworkState(String networkId, long historyId, long revision,
                                Map<String, ServerItem> servers, Map<String, GroupItem> groups,
                                Map<String, PersistentServerItem> persistentServers, Map<String, ServerMetrics> metrics) {
        this.networkId = networkId;
        this.historyId = historyId;
        this.revision = revision;
        this.serverItemsById = servers;
        this.groupItemsById = groups;
        this.persistentServerItemsById = persistentServers;
        this.metricsByServerId = metrics;
    }

    static IndexedNetworkState createFromSnapshot(NetworkState snapshot, String networkId) {
        var servers = indexServers(networkId, snapshot.getServersList());
        var groups = indexGroups(snapshot.getServerGroupsList());
        var persistentServers = indexPersistentServers(snapshot.getPersistentServersList());
        var metrics = indexMetrics(snapshot.getMetricsList());
        return new IndexedNetworkState(networkId, snapshot.getHistoryId(), snapshot.getRevision(),
                servers, groups, persistentServers, metrics);
    }

    long historyId() {
        return historyId;
    }

    long revision() {
        return revision;
    }

    boolean coversRevision(long requestedRevision) {
        return Long.compareUnsigned(revision, requestedRevision) >= 0;
    }

    IndexedNetworkState withBatch(StateBatch batch) {
        var servers = updated(serverItemsById, indexServers(networkId, batch.getServersList()), batch.getDeletedServerIdsList());
        var groups = updated(groupItemsById, indexGroups(batch.getServerGroupsList()), batch.getDeletedServerGroupIdsList());
        var persistentServers = updated(persistentServerItemsById,
                indexPersistentServers(batch.getPersistentServersList()), batch.getDeletedPersistentServerIdsList());
        return new IndexedNetworkState(networkId, historyId, batch.getRevision(),
                servers, groups, persistentServers, metricsByServerId);
    }

    private static <T> Map<String, T> updated(Map<String, T> current, Map<String, T> changes, List<ByteString> deletions) {
        if (changes.isEmpty() && deletions.isEmpty()) {
            return current;
        }
        Map<String, T> result = new HashMap<>(current);
        result.putAll(changes);
        for (ByteString id : deletions) {
            result.remove(toUuidText(id));
        }
        return Map.copyOf(result);
    }

    IndexedNetworkState withMetrics(List<StateServerMetrics> metrics) {
        return new IndexedNetworkState(networkId, historyId, revision,
                serverItemsById, groupItemsById, persistentServerItemsById, indexMetrics(metrics));
    }

    long computeChecksum() {
        long checksum = 0;
        for (ServerItem serverItem : serverItemsById.values()) {
            checksum ^= serverItem.contentHash();
        }
        for (GroupItem groupItem : groupItemsById.values()) {
            checksum ^= groupItem.contentHash();
        }
        for (PersistentServerItem persistentServerItem : persistentServerItemsById.values()) {
            checksum ^= persistentServerItem.contentHash();
        }
        return checksum;
    }

    NetworkContents buildContents() {
        List<ServerDetails> servers = sortedServers();
        List<Group> groups = sortedGroups();
        Map<String, Integer> playerCounts = countPlayersByPersistentServerId(servers);
        List<PersistentServer> persistentServers = buildPersistentServers(playerCounts);
        return new NetworkContents(historyId, revision, servers, metricsByServerId, groups, persistentServers);
    }

    private List<ServerDetails> sortedServers() {
        List<ServerDetails> servers = new ArrayList<>(serverItemsById.size());
        for (ServerItem item : serverItemsById.values()) {
            servers.add(item.details());
        }
        servers.sort(Comparator.comparing(ServerDetails::serverGroupId, Comparator.nullsLast(Comparator.naturalOrder()))
                .thenComparingInt(ServerDetails::numericalId)
                .thenComparing(ServerDetails::serverId));
        return servers;
    }

    private List<Group> sortedGroups() {
        List<GroupItem> groups = new ArrayList<>(groupItemsById.values());
        groups.sort(Comparator.comparingLong(GroupItem::createdAtMicros).reversed()
                .thenComparing(item -> item.group().getServerGroupId()));
        return groups.stream().map(GroupItem::group).toList();
    }

    private Map<String, Integer> countPlayersByPersistentServerId(List<ServerDetails> servers) {
        Map<String, Integer> counts = new HashMap<>();
        for (ServerDetails server : servers) {
            if (server.persistentServerId() == null) {
                continue;
            }
            if (server.state() != ServerState.AVAILABLE && server.state() != ServerState.INGAME) {
                continue;
            }
            ServerMetrics metrics = metricsByServerId.get(server.serverId());
            if (metrics != null) {
                counts.merge(server.persistentServerId(), metrics.playerCount(), Integer::sum);
            }
        }
        return counts;
    }

    private List<PersistentServer> buildPersistentServers(Map<String, Integer> playerCounts) {
        List<PersistentServerItem> items = new ArrayList<>(persistentServerItemsById.values());
        items.sort(Comparator.comparingLong(PersistentServerItem::createdAtMicros).reversed()
                .thenComparing(PersistentServerItem::id));
        List<PersistentServer> servers = new ArrayList<>(items.size());
        for (PersistentServerItem item : items) {
            int players = playerCounts.getOrDefault(item.id(), 0);
            servers.add(new PersistentServerImpl(item.id(), item.settings(), item.serverhostId(), players));
        }
        return servers;
    }

    private static Map<String, ServerItem> indexServers(String networkId, List<StateServer> servers) {
        Map<String, ServerItem> items = new HashMap<>();
        for (StateServer server : servers) {
            ServerDetails details = NetworkStateMapper.toServerDetails(networkId, server);
            items.put(details.serverId(), new ServerItem(details, server.getContentHash()));
        }
        return Map.copyOf(items);
    }

    private static Map<String, GroupItem> indexGroups(List<StateServerGroup> groups) {
        Map<String, GroupItem> items = new HashMap<>();
        for (StateServerGroup row : groups) {
            Group group = NetworkStateMapper.toGroup(row);
            items.put(group.getServerGroupId(), new GroupItem(group, row.getCreatedAtMicros(), row.getContentHash()));
        }
        return Map.copyOf(items);
    }

    private static Map<String, PersistentServerItem> indexPersistentServers(List<StatePersistentServer> servers) {
        Map<String, PersistentServerItem> items = new HashMap<>();
        for (StatePersistentServer server : servers) {
            String id = toUuidText(server.getId());
            String hostId = server.hasServerhostId() ? toUuidText(server.getServerhostId()) : null;
            ServerSettings settings = NetworkStateMapper.toSettings(server);
            items.put(id, new PersistentServerItem(id, settings, hostId, server.getCreatedAtMicros(), server.getContentHash()));
        }
        return Map.copyOf(items);
    }

    private static Map<String, ServerMetrics> indexMetrics(List<StateServerMetrics> metrics) {
        Map<String, ServerMetrics> items = new HashMap<>();
        for (StateServerMetrics row : metrics) {
            items.put(toUuidText(row.getServerId()), NetworkStateMapper.toMetrics(row));
        }
        return Map.copyOf(items);
    }
}
