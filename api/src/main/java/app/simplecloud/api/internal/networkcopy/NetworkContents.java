package app.simplecloud.api.internal.networkcopy;

import app.simplecloud.api.internal.config.StateColumnMapper;
import app.simplecloud.api.internal.group.GroupImpl;
import app.simplecloud.api.internal.persistentserver.PersistentServerImpl;
import app.simplecloud.api.internal.server.ServerImpl;
import build.buf.gen.simplecloud.controller.v2.StatePersistentServer;
import build.buf.gen.simplecloud.controller.v2.StateServer;
import build.buf.gen.simplecloud.controller.v2.StateServerGroup;
import build.buf.gen.simplecloud.controller.v2.StateServerMetrics;
import com.google.protobuf.ByteString;
import org.jetbrains.annotations.Nullable;

import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * The network at one revision, as plugins see it. It never changes, so everything read from it fits together.
 * All plugins get the same objects. Everything is in the order of the controller's lists.
 */
public final class NetworkContents {

    private static final Comparator<ByteString> ID_ORDER = ByteString.unsignedLexicographicalComparator();
    private static final Comparator<StateServer> SERVER_ORDER = Comparator
            .comparing(StateServer::hasServerGroupId, Comparator.reverseOrder())
            .thenComparing(StateServer::getServerGroupId, ID_ORDER)
            .thenComparingInt(StateServer::getNumericalId)
            .thenComparing(StateServer::getId, ID_ORDER);
    private static final Comparator<StateServerGroup> GROUP_ORDER = Comparator
            .comparingLong(StateServerGroup::getCreatedAtMicros).reversed()
            .thenComparing(StateServerGroup::getId, ID_ORDER);
    private static final Comparator<StatePersistentServer> PERSISTENT_SERVER_ORDER = Comparator
            .comparingLong(StatePersistentServer::getCreatedAtMicros).reversed()
            .thenComparing(StatePersistentServer::getId, ID_ORDER);

    private final NetworkRows rows;
    private final Map<String, GroupImpl> groupsById = new LinkedHashMap<>();
    private final Map<String, PersistentServerImpl> persistentServersById = new LinkedHashMap<>();
    private final Map<String, ServerImpl> serversById = new LinkedHashMap<>();

    NetworkContents(String networkId, NetworkRows rows) {
        this.rows = rows;
        addGroups();
        addPersistentServers();
        // Last, because servers refer to their group or persistent server.
        addServers(networkId);
    }

    public Collection<ServerImpl> getServers() {
        return Collections.unmodifiableCollection(serversById.values());
    }

    public @Nullable ServerImpl findServer(String id) {
        return serversById.get(id);
    }

    public Collection<GroupImpl> getGroups() {
        return Collections.unmodifiableCollection(groupsById.values());
    }

    public @Nullable GroupImpl findGroup(String id) {
        return groupsById.get(id);
    }

    public Collection<PersistentServerImpl> getPersistentServers() {
        return Collections.unmodifiableCollection(persistentServersById.values());
    }

    public @Nullable PersistentServerImpl findPersistentServer(String id) {
        return persistentServersById.get(id);
    }

    NetworkRows getRows() {
        return rows;
    }

    StateRevision getRevision() {
        return rows.revision();
    }

    private void addGroups() {
        rows.groups().values().stream().sorted(GROUP_ORDER).forEach(row -> {
            GroupImpl group = new GroupImpl(row);
            groupsById.put(group.getServerGroupId(), group);
        });
    }

    private void addPersistentServers() {
        Map<ByteString, Integer> playerCounts = countPlayersByPersistentServer();
        rows.persistentServers().values().stream().sorted(PERSISTENT_SERVER_ORDER).forEach(row -> {
            int playerCount = playerCounts.getOrDefault(row.getId(), 0);
            PersistentServerImpl persistentServer = new PersistentServerImpl(row, playerCount);
            persistentServersById.put(persistentServer.getPersistentServerId(), persistentServer);
        });
    }

    private void addServers(String networkId) {
        rows.servers().values().stream().sorted(SERVER_ORDER).forEach(row -> {
            GroupImpl group = groupsById.get(StateColumnMapper.mapId(row.getServerGroupId()));
            PersistentServerImpl persistentServer =
                    persistentServersById.get(StateColumnMapper.mapId(row.getPersistentServerId()));
            ServerImpl server = new ServerImpl(networkId, row, getMetricsOrEmpty(row), group, persistentServer);
            serversById.put(server.getServerId(), server);
        });
    }

    private Map<ByteString, Integer> countPlayersByPersistentServer() {
        Map<ByteString, Integer> playerCounts = new HashMap<>();
        for (StateServer server : rows.servers().values()) {
            if (server.hasPersistentServerId() && acceptsPlayers(server)) {
                int playerCount = getMetricsOrEmpty(server).getPlayerCount();
                playerCounts.merge(server.getPersistentServerId(), playerCount, Integer::sum);
            }
        }
        return playerCounts;
    }

    /** The controller counts the players of only these servers. */
    private static boolean acceptsPlayers(StateServer server) {
        return server.getState().equals("AVAILABLE") || server.getState().equals("INGAME");
    }

    // The controller leaves out servers that have not reported lately. They count as empty.
    private StateServerMetrics getMetricsOrEmpty(StateServer server) {
        return rows.metrics().getOrDefault(server.getId(), StateServerMetrics.getDefaultInstance());
    }
}
