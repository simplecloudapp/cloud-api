package app.simplecloud.api.internal.networkcopy;

import app.simplecloud.api.internal.model.ServerDetails;
import app.simplecloud.api.internal.model.ServerMetrics;
import app.simplecloud.api.internal.model.ServerSettings;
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
    private static final ServerMetrics NO_METRICS = new ServerMetrics(0, 0.0, 0.0, "");

    private final String networkId;
    private final long historyId;
    private final long revision;
    private final Map<String, Entry<ServerDetails>> serversById;
    private final Map<String, Entry<GroupDetails>> groupsById;
    private final Map<String, Entry<PersistentServerDetails>> persistentServersById;
    private final Map<String, ServerMetrics> metricsByServerId;

    private record Entry<T>(T details, long contentHash) {
    }

    record GroupDetails(String id, ServerSettings settings, long createdAtMicros) {
    }

    record PersistentServerDetails(String id, ServerSettings settings, @Nullable String serverhostId,
                                   long createdAtMicros) {
    }

    private IndexedNetworkState(String networkId, long historyId, long revision,
                                Map<String, Entry<ServerDetails>> servers,
                                Map<String, Entry<GroupDetails>> groups,
                                Map<String, Entry<PersistentServerDetails>> persistentServers,
                                Map<String, ServerMetrics> metrics) {
        this.networkId = networkId;
        this.historyId = historyId;
        this.revision = revision;
        this.serversById = servers;
        this.groupsById = groups;
        this.persistentServersById = persistentServers;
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
        var servers = updated(serversById, indexServers(networkId, batch.getServersList()), batch.getDeletedServerIdsList());
        var groups = updated(groupsById, indexGroups(batch.getServerGroupsList()), batch.getDeletedServerGroupIdsList());
        var persistentServers = updated(persistentServersById,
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
                serversById, groupsById, persistentServersById, indexMetrics(metrics));
    }

    long computeChecksum() {
        return checksum(serversById) ^ checksum(groupsById) ^ checksum(persistentServersById);
    }

    private static <T> long checksum(Map<String, Entry<T>> entries) {
        long checksum = 0;
        for (Entry<T> entry : entries.values()) {
            checksum ^= entry.contentHash();
        }
        return checksum;
    }

    ServerMetrics metricsFor(String serverId) {
        return metricsByServerId.getOrDefault(serverId, NO_METRICS);
    }

    List<ServerDetails> sortedServers() {
        Comparator<ServerDetails> order = Comparator
                .comparing(ServerDetails::serverGroupId, Comparator.nullsLast(Comparator.naturalOrder()))
                .thenComparingInt(ServerDetails::numericalId)
                .thenComparing(ServerDetails::serverId);
        return sortedDetails(serversById, order);
    }

    List<GroupDetails> sortedGroups() {
        Comparator<GroupDetails> order = Comparator.comparingLong(GroupDetails::createdAtMicros).reversed()
                .thenComparing(GroupDetails::id);
        return sortedDetails(groupsById, order);
    }

    List<PersistentServerDetails> sortedPersistentServers() {
        Comparator<PersistentServerDetails> order = Comparator.comparingLong(PersistentServerDetails::createdAtMicros)
                .reversed().thenComparing(PersistentServerDetails::id);
        return sortedDetails(persistentServersById, order);
    }

    private static <T> List<T> sortedDetails(Map<String, Entry<T>> entries, Comparator<T> order) {
        List<T> details = new ArrayList<>(entries.size());
        for (Entry<T> entry : entries.values()) {
            details.add(entry.details());
        }
        details.sort(order);
        return details;
    }

    private static Map<String, Entry<ServerDetails>> indexServers(String networkId, List<StateServer> servers) {
        Map<String, Entry<ServerDetails>> byId = new HashMap<>();
        for (StateServer server : servers) {
            ServerDetails details = NetworkStateMapper.toServerDetails(networkId, server);
            byId.put(details.serverId(), new Entry<>(details, server.getContentHash()));
        }
        return Map.copyOf(byId);
    }

    private static Map<String, Entry<GroupDetails>> indexGroups(List<StateServerGroup> groups) {
        Map<String, Entry<GroupDetails>> byId = new HashMap<>();
        for (StateServerGroup group : groups) {
            String id = toUuidText(group.getId());
            ServerSettings settings = NetworkStateMapper.toSettings(group);
            GroupDetails details = new GroupDetails(id, settings, group.getCreatedAtMicros());
            byId.put(id, new Entry<>(details, group.getContentHash()));
        }
        return Map.copyOf(byId);
    }

    private static Map<String, Entry<PersistentServerDetails>> indexPersistentServers(List<StatePersistentServer> servers) {
        Map<String, Entry<PersistentServerDetails>> byId = new HashMap<>();
        for (StatePersistentServer server : servers) {
            String id = toUuidText(server.getId());
            String hostId = server.hasServerhostId() ? toUuidText(server.getServerhostId()) : null;
            ServerSettings settings = NetworkStateMapper.toSettings(server);
            PersistentServerDetails details = new PersistentServerDetails(id, settings, hostId, server.getCreatedAtMicros());
            byId.put(id, new Entry<>(details, server.getContentHash()));
        }
        return Map.copyOf(byId);
    }

    private static Map<String, ServerMetrics> indexMetrics(List<StateServerMetrics> metrics) {
        Map<String, ServerMetrics> items = new HashMap<>();
        for (StateServerMetrics row : metrics) {
            items.put(toUuidText(row.getServerId()), NetworkStateMapper.toMetrics(row));
        }
        return Map.copyOf(items);
    }
}
