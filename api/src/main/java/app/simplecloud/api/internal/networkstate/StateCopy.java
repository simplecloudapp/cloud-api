package app.simplecloud.api.internal.networkstate;

import build.buf.gen.simplecloud.controller.v2.NetworkState;
import build.buf.gen.simplecloud.controller.v2.StateBatch;
import build.buf.gen.simplecloud.controller.v2.StatePersistentServer;
import build.buf.gen.simplecloud.controller.v2.StateServer;
import build.buf.gen.simplecloud.controller.v2.StateServerGroup;
import build.buf.gen.simplecloud.controller.v2.StateServerMetrics;
import com.google.protobuf.ByteString;

import java.nio.ByteBuffer;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;

/**
 * An unchangeable copy of one network's servers, server groups and persistent servers at one revision,
 * with the server metrics of the latest pulse.
 */
final class StateCopy {

    private final long historyId;
    private final long revision;
    private final long writesBeforeLoad;
    private final Map<UUID, StateServer> servers;
    private final Map<UUID, StateServerGroup> serverGroups;
    private final Map<UUID, StatePersistentServer> persistentServers;
    private final Map<UUID, StateServerMetrics> metrics;

    private StateCopy(
            long historyId,
            long revision,
            long writesBeforeLoad,
            Map<UUID, StateServer> servers,
            Map<UUID, StateServerGroup> serverGroups,
            Map<UUID, StatePersistentServer> persistentServers,
            Map<UUID, StateServerMetrics> metrics
    ) {
        this.historyId = historyId;
        this.revision = revision;
        this.writesBeforeLoad = writesBeforeLoad;
        this.servers = servers;
        this.serverGroups = serverGroups;
        this.persistentServers = persistentServers;
        this.metrics = metrics;
    }

    /**
     * @param writesBeforeLoad how many of this client's writes had finished when the snapshot's load
     *                         started; the copy shows each of them
     */
    static StateCopy fromSnapshot(NetworkState snapshot, long writesBeforeLoad) {
        return new StateCopy(
                snapshot.getHistoryId(),
                snapshot.getRevision(),
                writesBeforeLoad,
                indexById(snapshot.getServersList(), StateServer::getId),
                indexById(snapshot.getServerGroupsList(), StateServerGroup::getId),
                indexById(snapshot.getPersistentServersList(), StatePersistentServer::getId),
                indexById(snapshot.getMetricsList(), StateServerMetrics::getServerId)
        );
    }

    /**
     * Returns this copy with the batch's changes. The caller checks that the batch has this copy's
     * history and builds on this copy's revision or an earlier one.
     */
    StateCopy applyBatch(StateBatch batch) {
        Map<UUID, StateServer> changedServers = new HashMap<>(servers);
        Map<UUID, StateServerGroup> changedServerGroups = new HashMap<>(serverGroups);
        Map<UUID, StatePersistentServer> changedPersistentServers = new HashMap<>(persistentServers);

        replaceItems(changedServers, batch.getServersList(), StateServer::getId, batch.getDeletedServerIdsList());
        replaceItems(changedServerGroups, batch.getServerGroupsList(), StateServerGroup::getId,
                batch.getDeletedServerGroupIdsList());
        replaceItems(changedPersistentServers, batch.getPersistentServersList(), StatePersistentServer::getId,
                batch.getDeletedPersistentServerIdsList());

        return new StateCopy(
                historyId,
                batch.getRevision(),
                writesBeforeLoad,
                Map.copyOf(changedServers),
                Map.copyOf(changedServerGroups),
                Map.copyOf(changedPersistentServers),
                metrics
        );
    }

    StateCopy withMetrics(List<StateServerMetrics> pulseMetrics) {
        return new StateCopy(
                historyId,
                revision,
                writesBeforeLoad,
                servers,
                serverGroups,
                persistentServers,
                indexById(pulseMetrics, StateServerMetrics::getServerId)
        );
    }

    /**
     * Computes the checksum the controller sends in a pulse: the XOR of every item's content hash.
     */
    long computeChecksum() {
        long checksum = 0;
        for (StateServer server : servers.values()) {
            checksum ^= server.getContentHash();
        }
        for (StateServerGroup serverGroup : serverGroups.values()) {
            checksum ^= serverGroup.getContentHash();
        }
        for (StatePersistentServer persistentServer : persistentServers.values()) {
            checksum ^= persistentServer.getContentHash();
        }
        return checksum;
    }

    long historyId() {
        return historyId;
    }

    long revision() {
        return revision;
    }

    long writesBeforeLoad() {
        return writesBeforeLoad;
    }

    Map<UUID, StateServer> servers() {
        return servers;
    }

    Map<UUID, StateServerGroup> serverGroups() {
        return serverGroups;
    }

    Map<UUID, StatePersistentServer> persistentServers() {
        return persistentServers;
    }

    Map<UUID, StateServerMetrics> metrics() {
        return metrics;
    }

    static UUID toUuid(ByteString id) {
        ByteBuffer bytes = id.asReadOnlyByteBuffer();
        return new UUID(bytes.getLong(), bytes.getLong());
    }

    private static <T> Map<UUID, T> indexById(List<T> items, Function<T, ByteString> idOf) {
        Map<UUID, T> itemsById = new HashMap<>();
        for (T item : items) {
            itemsById.put(toUuid(idOf.apply(item)), item);
        }
        return Map.copyOf(itemsById);
    }

    private static <T> void replaceItems(
            Map<UUID, T> itemsById,
            List<T> changedItems,
            Function<T, ByteString> idOf,
            List<ByteString> deletedIds
    ) {
        for (T item : changedItems) {
            itemsById.put(toUuid(idOf.apply(item)), item);
        }
        for (ByteString deletedId : deletedIds) {
            itemsById.remove(toUuid(deletedId));
        }
    }
}
