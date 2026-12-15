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

final class NetworkCopy {
    private final String networkId;
    private final long historyId;
    private long revision;
    private final Map<String, ServerItem> serverItemsById = new HashMap<>();
    private final Map<String, GroupItem> groupItemsById = new HashMap<>();
    private final Map<String, PersistentServerItem> persistentServerItemsById = new HashMap<>();
    private Map<String, StateServerMetrics> metricsByServerId = new HashMap<>();

    // Player counts change between batches, so build server summaries with each pulse.
    private record ServerItem(StateServer server, @Nullable Map<String, Object> properties) {
    }

    private record GroupItem(ModelsServerGroupSummary summary, long createdAtMicros, long contentHash) {
    }

    private record PersistentServerItem(ModelsPersistentServerSummary summary, long createdAtMicros, long contentHash) {
    }

    private NetworkCopy(String networkId, long historyId, long revision) {
        this.networkId = networkId;
        this.historyId = historyId;
        this.revision = revision;
    }

    static NetworkCopy createFromSnapshot(NetworkState snapshot, String networkId) {
        NetworkCopy networkCopy = new NetworkCopy(networkId, snapshot.getHistoryId(), snapshot.getRevision());
        for (StateServer server : snapshot.getServersList()) {
            networkCopy.putServer(server);
        }
        for (StateServerGroup group : snapshot.getServerGroupsList()) {
            networkCopy.putGroup(group);
        }
        for (StatePersistentServer persistentServer : snapshot.getPersistentServersList()) {
            networkCopy.putPersistentServer(persistentServer);
        }
        networkCopy.replaceMetrics(snapshot.getMetricsList());
        return networkCopy;
    }

    long historyId() {
        return historyId;
    }

    long revision() {
        return revision;
    }

    // A parse error can leave a batch partially applied. Discard the copy on failure.
    void applyBatch(StateBatch batch) {
        for (StateServer server : batch.getServersList()) {
            putServer(server);
        }
        for (ByteString id : batch.getDeletedServerIdsList()) {
            serverItemsById.remove(toUuidText(id));
        }
        for (StateServerGroup group : batch.getServerGroupsList()) {
            putGroup(group);
        }
        for (ByteString id : batch.getDeletedServerGroupIdsList()) {
            groupItemsById.remove(toUuidText(id));
        }
        for (StatePersistentServer persistentServer : batch.getPersistentServersList()) {
            putPersistentServer(persistentServer);
        }
        for (ByteString id : batch.getDeletedPersistentServerIdsList()) {
            persistentServerItemsById.remove(toUuidText(id));
        }
        revision = batch.getRevision();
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

    void replaceMetrics(List<StateServerMetrics> metrics) {
        Map<String, StateServerMetrics> newMetricsByServerId = new HashMap<>();
        for (StateServerMetrics serverMetrics : metrics) {
            newMetricsByServerId.put(toUuidText(serverMetrics.getServerId()), serverMetrics);
        }
        metricsByServerId = newMetricsByServerId;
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

    private void putServer(StateServer server) {
        Map<String, Object> properties = StateSummaryMapper.readProperties(server.getPropertiesJson());
        serverItemsById.put(toUuidText(server.getId()), new ServerItem(server, properties));
    }

    private void putGroup(StateServerGroup group) {
        ModelsServerGroupSummary summary = StateSummaryMapper.buildGroupSummary(group);
        long createdAtMicros = group.getCreatedAtMicros();
        GroupItem item = new GroupItem(summary, createdAtMicros, group.getContentHash());
        groupItemsById.put(summary.getServerGroupId(), item);
    }

    private void putPersistentServer(StatePersistentServer persistentServer) {
        ModelsPersistentServerSummary summary = StateSummaryMapper.buildPersistentServerSummary(persistentServer);
        long createdAtMicros = persistentServer.getCreatedAtMicros();
        PersistentServerItem item = new PersistentServerItem(summary, createdAtMicros, persistentServer.getContentHash());
        persistentServerItemsById.put(summary.getPersistentServerId(), item);
    }
}
