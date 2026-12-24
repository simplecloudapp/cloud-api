package app.simplecloud.api.internal.networkcopy;

import app.simplecloud.api.group.Group;
import app.simplecloud.api.internal.config.StateColumnMapper;
import app.simplecloud.api.internal.group.GroupImpl;
import app.simplecloud.api.internal.persistentserver.PersistentServerImpl;
import app.simplecloud.api.internal.server.ServerImpl;
import app.simplecloud.api.persistentserver.PersistentServer;
import build.buf.gen.simplecloud.controller.v2.StatePersistentServer;
import build.buf.gen.simplecloud.controller.v2.StateServer;
import build.buf.gen.simplecloud.controller.v2.StateServerGroup;
import com.google.protobuf.ByteString;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The network at one revision, as plugins see it. A change creates new contents, so everything read from one of them
 * fits together. All plugins get the same objects. Everything is in the order of the controller's lists.
 */
public final class NetworkContents {

    private static final Comparator<ByteString> ID_ORDER = ByteString.unsignedLexicographicalComparator();
    private static final Comparator<StateServer> SERVER_ORDER = Comparator
            // Servers without a group come last.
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
    private final Map<String, Group> groupsById;
    private final Map<String, PersistentServer> persistentServersById;
    private final Map<String, ServerImpl> serversById;

    NetworkContents(String networkId, NetworkRows rows) {
        this.rows = rows;
        this.groupsById = createGroups(rows);
        this.persistentServersById = createPersistentServers(rows);
        this.serversById = createServers(networkId, rows, groupsById, persistentServersById);
    }

    public Collection<ServerImpl> getServers() {
        return Collections.unmodifiableCollection(serversById.values());
    }

    public @Nullable ServerImpl findServer(String id) {
        return serversById.get(id);
    }

    public Collection<Group> getGroups() {
        return Collections.unmodifiableCollection(groupsById.values());
    }

    public @Nullable Group findGroup(String id) {
        return groupsById.get(id);
    }

    public Collection<PersistentServer> getPersistentServers() {
        return Collections.unmodifiableCollection(persistentServersById.values());
    }

    public @Nullable PersistentServer findPersistentServer(String id) {
        return persistentServersById.get(id);
    }

    NetworkRows getRows() {
        return rows;
    }

    StateRevision getRevision() {
        return rows.revision();
    }

    private static Map<String, Group> createGroups(NetworkRows rows) {
        Map<String, Group> groupsById = new LinkedHashMap<>();
        for (StateServerGroup row : sort(rows.groups().values(), GROUP_ORDER)) {
            Group group = new GroupImpl(row);
            groupsById.put(group.getServerGroupId(), group);
        }
        return groupsById;
    }

    private static Map<String, PersistentServer> createPersistentServers(NetworkRows rows) {
        Map<String, PersistentServer> persistentServersById = new LinkedHashMap<>();
        Map<ByteString, Integer> playerCounts = countPlayersByPersistentServer(rows);
        for (StatePersistentServer row : sort(rows.persistentServers().values(), PERSISTENT_SERVER_ORDER)) {
            int playerCount = playerCounts.getOrDefault(row.getId(), 0);
            PersistentServer persistentServer = new PersistentServerImpl(row, playerCount);
            persistentServersById.put(persistentServer.getPersistentServerId(), persistentServer);
        }
        return persistentServersById;
    }

    private static Map<String, ServerImpl> createServers(
            String networkId,
            NetworkRows rows,
            Map<String, Group> groupsById,
            Map<String, PersistentServer> persistentServersById
    ) {
        Map<String, ServerImpl> serversById = new LinkedHashMap<>();
        for (StateServer row : sort(rows.servers().values(), SERVER_ORDER)) {
            Group group = groupsById.get(StateColumnMapper.mapId(row.getServerGroupId()));
            PersistentServer persistentServer =
                    persistentServersById.get(StateColumnMapper.mapId(row.getPersistentServerId()));
            ServerImpl server = new ServerImpl(networkId, row, rows.getMetrics(row), group, persistentServer);
            serversById.put(server.getServerId(), server);
        }
        return serversById;
    }

    private static <T> List<T> sort(Collection<T> rows, Comparator<T> order) {
        List<T> sorted = new ArrayList<>(rows);
        sorted.sort(order);
        return sorted;
    }

    private static Map<ByteString, Integer> countPlayersByPersistentServer(NetworkRows rows) {
        Map<ByteString, Integer> playerCounts = new HashMap<>();
        for (StateServer server : rows.servers().values()) {
            if (server.hasPersistentServerId() && acceptsPlayers(server)) {
                int playerCount = rows.getMetrics(server).getPlayerCount();
                playerCounts.merge(server.getPersistentServerId(), playerCount, Integer::sum);
            }
        }
        return playerCounts;
    }

    /** The controller counts the players of only these servers. */
    private static boolean acceptsPlayers(StateServer server) {
        return server.getState().equals("AVAILABLE") || server.getState().equals("INGAME");
    }
}
