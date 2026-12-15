package app.simplecloud.api.internal.state;

import build.buf.gen.simplecloud.controller.v2.*;
import com.google.protobuf.ByteString;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

import static app.simplecloud.api.internal.state.StateModels.id;

// A read holds one revision, including the parents of its servers, even if a batch arrives mid-query.
record NetworkCopy(long history, long revision,
                   Map<String, StateServer> servers,
                   Map<String, StateServerGroup> groups,
                   Map<String, StatePersistentServer> persistentServers,
                   Map<String, StateServerMetrics> metrics) {

    static NetworkCopy from(NetworkState snapshot) {
        return new NetworkCopy(snapshot.getHistoryId(), snapshot.getRevision(),
                index(snapshot.getServersList(), StateServer::getId),
                index(snapshot.getServerGroupsList(), StateServerGroup::getId),
                index(snapshot.getPersistentServersList(), StatePersistentServer::getId),
                index(snapshot.getMetricsList(), StateServerMetrics::getServerId));
    }

    NetworkCopy apply(StateBatch batch) {
        return new NetworkCopy(history, batch.getRevision(),
                update(servers, batch.getServersList(), StateServer::getId, batch.getDeletedServerIdsList()),
                update(groups, batch.getServerGroupsList(), StateServerGroup::getId, batch.getDeletedServerGroupIdsList()),
                update(persistentServers, batch.getPersistentServersList(), StatePersistentServer::getId,
                        batch.getDeletedPersistentServerIdsList()),
                metrics);
    }

    NetworkCopy withMetrics(List<StateServerMetrics> fresh) {
        return new NetworkCopy(history, revision, servers, groups, persistentServers,
                index(fresh, StateServerMetrics::getServerId));
    }

    long checksum() {
        long checksum = 0;
        for (var server : servers.values()) checksum ^= server.getContentHash();
        for (var group : groups.values()) checksum ^= group.getContentHash();
        for (var server : persistentServers.values()) checksum ^= server.getContentHash();
        return checksum;
    }

    private static <T> Map<String, T> index(List<T> rows, Function<T, ByteString> key) {
        return update(Map.of(), rows, key, List.of());
    }

    private static <T> Map<String, T> update(Map<String, T> previous, List<T> rows,
                                              Function<T, ByteString> key, List<ByteString> deleted) {
        if (rows.isEmpty() && deleted.isEmpty()) return previous;
        Map<String, T> next = new HashMap<>(previous);
        for (ByteString removed : deleted) next.remove(id(removed));
        for (T row : rows) next.put(id(key.apply(row)), row);
        return next;
    }
}
