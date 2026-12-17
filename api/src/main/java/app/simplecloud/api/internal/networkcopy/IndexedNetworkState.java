package app.simplecloud.api.internal.networkcopy;

import app.simplecloud.api.web.models.ModelsPersistentServerSummary;
import app.simplecloud.api.web.models.ModelsServerGroupSummary;
import app.simplecloud.api.web.models.ModelsServerSummary;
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

import static app.simplecloud.api.internal.networkcopy.StateSummaryMapper.toUuidText;

final class IndexedNetworkState {
    private final String networkId;
    private final long historyId;
    private final long revision;
    private final Map<String, ServerItem> serverItemsById;
    private final Map<String, GroupItem> groupItemsById;
    private final Map<String, PersistentServerItem> persistentServerItemsById;
    private final Map<String, StateServerMetrics> metricsByServerId;

    // Player counts change between batches, so build server summaries with each pulse.
    private record ServerItem(StateServer server, @Nullable Map<String, Object> properties) {
    }

    private record GroupItem(ModelsServerGroupSummary summary, long createdAtMicros, long contentHash) {
    }

    private record PersistentServerItem(ModelsPersistentServerSummary summary, long createdAtMicros, long contentHash) {
    }

    private IndexedNetworkState(String networkId, long historyId, long revision,
                        Map<String, ServerItem> servers, Map<String, GroupItem> groups,
                        Map<String, PersistentServerItem> persistentServers, Map<String, StateServerMetrics> metrics) {
        this.networkId = networkId;
        this.historyId = historyId;
        this.revision = revision;
        this.serverItemsById = servers;
        this.groupItemsById = groups;
        this.persistentServerItemsById = persistentServers;
        this.metricsByServerId = metrics;
    }

    static IndexedNetworkState createFromSnapshot(NetworkState snapshot, String networkId) {
        var servers = indexServers(snapshot.getServersList());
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
        var servers = updated(serverItemsById, indexServers(batch.getServersList()), batch.getDeletedServerIdsList());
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
            checksum ^= serverItem.server().getContentHash();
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
        List<ModelsServerSummary> servers = buildServerSummaries();
        List<ModelsServerGroupSummary> groups = buildGroupSummaries();
        List<ModelsPersistentServerSummary> persistentServers = buildPersistentServerSummaries();
        return new NetworkContents(historyId, revision, servers, groups, persistentServers);
    }

    private List<ModelsServerSummary> buildServerSummaries() {
        List<ModelsServerSummary> servers = new ArrayList<>(serverItemsById.size());
        for (Map.Entry<String, ServerItem> entry : serverItemsById.entrySet()) {
            ServerItem item = entry.getValue();
            StateServerMetrics metrics = metricsByServerId.get(entry.getKey());
            servers.add(StateSummaryMapper.buildServerSummary(networkId, item.server(), item.properties(), metrics));
        }
        servers.sort(Comparator.comparing(ModelsServerSummary::getServerGroupId, Comparator.nullsLast(Comparator.naturalOrder()))
                .thenComparingInt(ModelsServerSummary::getNumericalId)
                .thenComparing(ModelsServerSummary::getServerId));
        return servers;
    }

    private List<ModelsServerGroupSummary> buildGroupSummaries() {
        List<GroupItem> groups = new ArrayList<>(groupItemsById.values());
        groups.sort(Comparator.comparingLong(GroupItem::createdAtMicros).reversed()
                .thenComparing(group -> group.summary().getServerGroupId()));
        return groups.stream().map(GroupItem::summary).toList();
    }

    private List<ModelsPersistentServerSummary> buildPersistentServerSummaries() {
        List<PersistentServerItem> items = new ArrayList<>(persistentServerItemsById.values());
        items.sort(Comparator.comparingLong(PersistentServerItem::createdAtMicros).reversed()
                .thenComparing(item -> item.summary().getPersistentServerId()));
        return items.stream().map(PersistentServerItem::summary).toList();
    }

    private static Map<String, ServerItem> indexServers(List<StateServer> servers) {
        Map<String, ServerItem> items = new HashMap<>();
        for (StateServer server : servers) {
            Map<String, Object> properties = StateSummaryMapper.readProperties(server.getPropertiesJson());
            items.put(toUuidText(server.getId()), new ServerItem(server, properties));
        }
        return Map.copyOf(items);
    }

    private static Map<String, GroupItem> indexGroups(List<StateServerGroup> groups) {
        Map<String, GroupItem> items = new HashMap<>();
        for (StateServerGroup group : groups) {
            ModelsServerGroupSummary summary = StateSummaryMapper.buildGroupSummary(group);
            items.put(summary.getServerGroupId(), new GroupItem(summary, group.getCreatedAtMicros(), group.getContentHash()));
        }
        return Map.copyOf(items);
    }

    private static Map<String, PersistentServerItem> indexPersistentServers(List<StatePersistentServer> servers) {
        Map<String, PersistentServerItem> items = new HashMap<>();
        for (StatePersistentServer server : servers) {
            ModelsPersistentServerSummary summary = StateSummaryMapper.buildPersistentServerSummary(server);
            PersistentServerItem item = new PersistentServerItem(summary, server.getCreatedAtMicros(), server.getContentHash());
            items.put(summary.getPersistentServerId(), item);
        }
        return Map.copyOf(items);
    }

    private static Map<String, StateServerMetrics> indexMetrics(List<StateServerMetrics> metrics) {
        Map<String, StateServerMetrics> items = new HashMap<>();
        for (StateServerMetrics serverMetrics : metrics) {
            items.put(toUuidText(serverMetrics.getServerId()), serverMetrics);
        }
        return Map.copyOf(items);
    }
}
