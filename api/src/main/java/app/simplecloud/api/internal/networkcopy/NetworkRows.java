package app.simplecloud.api.internal.networkcopy;

import build.buf.gen.simplecloud.controller.v2.NetworkState;
import build.buf.gen.simplecloud.controller.v2.StateBatch;
import build.buf.gen.simplecloud.controller.v2.StatePersistentServer;
import build.buf.gen.simplecloud.controller.v2.StateServer;
import build.buf.gen.simplecloud.controller.v2.StateServerGroup;
import build.buf.gen.simplecloud.controller.v2.StateServerMetrics;
import com.google.protobuf.ByteString;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/** The network's rows at one revision, as the controller sent them, by their IDs. Never changes. */
record NetworkRows(
        StateRevision revision,
        Map<ByteString, StateServer> servers,
        Map<ByteString, StateServerGroup> groups,
        Map<ByteString, StatePersistentServer> persistentServers,
        Map<ByteString, StateServerMetrics> metrics
) {

    static NetworkRows createFrom(NetworkState snapshot) {
        return new NetworkRows(
                new StateRevision(snapshot.getHistoryId(), snapshot.getRevision()),
                indexServers(snapshot.getServersList()),
                indexGroups(snapshot.getServerGroupsList()),
                indexPersistentServers(snapshot.getPersistentServersList()),
                indexMetrics(snapshot.getMetricsList())
        );
    }

    NetworkRows createWithBatch(StateBatch batch) {
        return new NetworkRows(
                new StateRevision(batch.getHistoryId(), batch.getRevision()),
                applyChanges(servers, indexServers(batch.getServersList()), batch.getDeletedServerIdsList()),
                applyChanges(groups, indexGroups(batch.getServerGroupsList()), batch.getDeletedServerGroupIdsList()),
                applyChanges(
                        persistentServers,
                        indexPersistentServers(batch.getPersistentServersList()),
                        batch.getDeletedPersistentServerIdsList()
                ),
                metrics
        );
    }

    NetworkRows createWithMetrics(List<StateServerMetrics> newMetrics) {
        return new NetworkRows(revision, servers, groups, persistentServers, indexMetrics(newMetrics));
    }

    /** The controller leaves out servers that have not reported lately. They count as empty. */
    StateServerMetrics getMetrics(StateServer server) {
        return metrics.getOrDefault(server.getId(), StateServerMetrics.getDefaultInstance());
    }

    /** The controller computes the same value from its database. */
    long calculateChecksum() {
        long checksum = 0;
        for (StateServer server : servers.values()) {
            checksum ^= server.getContentHash();
        }
        for (StateServerGroup group : groups.values()) {
            checksum ^= group.getContentHash();
        }
        for (StatePersistentServer persistentServer : persistentServers.values()) {
            checksum ^= persistentServer.getContentHash();
        }
        return checksum;
    }

    private static <T> Map<ByteString, T> applyChanges(
            Map<ByteString, T> current,
            Map<ByteString, T> changed,
            List<ByteString> deletedIds
    ) {
        Map<ByteString, T> updated = new HashMap<>(current);
        updated.putAll(changed);
        deletedIds.forEach(updated::remove);
        return updated;
    }

    private static Map<ByteString, StateServer> indexServers(List<StateServer> servers) {
        return servers.stream().collect(Collectors.toMap(StateServer::getId, Function.identity()));
    }

    private static Map<ByteString, StateServerGroup> indexGroups(List<StateServerGroup> groups) {
        return groups.stream().collect(Collectors.toMap(StateServerGroup::getId, Function.identity()));
    }

    private static Map<ByteString, StatePersistentServer> indexPersistentServers(List<StatePersistentServer> servers) {
        return servers.stream().collect(Collectors.toMap(StatePersistentServer::getId, Function.identity()));
    }

    private static Map<ByteString, StateServerMetrics> indexMetrics(List<StateServerMetrics> metrics) {
        return metrics.stream().collect(Collectors.toMap(StateServerMetrics::getServerId, Function.identity()));
    }
}
