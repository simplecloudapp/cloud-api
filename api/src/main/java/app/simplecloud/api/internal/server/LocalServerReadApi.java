package app.simplecloud.api.internal.server;

import app.simplecloud.api.base.ServerBase;
import app.simplecloud.api.internal.networkcopy.CopiedServer;
import app.simplecloud.api.internal.networkcopy.NetworkCopy;
import app.simplecloud.api.internal.networkcopy.NetworkCopySynchronizer;
import app.simplecloud.api.server.Server;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;

/**
 * Reads servers from the network copy, with the filters, order and ties of the Controller's server list.
 */
final class LocalServerReadApi implements InternalServerReadApi {

    private final NetworkCopySynchronizer networkCopySynchronizer;

    LocalServerReadApi(NetworkCopySynchronizer networkCopySynchronizer) {
        this.networkCopySynchronizer = networkCopySynchronizer;
    }

    @Override
    public CompletableFuture<Optional<Server>> findServerById(String id) {
        return networkCopySynchronizer.getAnsweringCopy()
                .thenApply(copy -> copy.findServer(id).map(Server.class::cast));
    }

    @Override
    public CompletableFuture<Optional<Server>> findServerByNumericalId(String groupName, int numericalId) {
        ServerFilter filter = ServerFilter.ofGroupNameAndNumericalId(groupName, numericalId);
        return networkCopySynchronizer.getAnsweringCopy()
                .thenApply(copy -> findMatches(copy, filter).stream().findFirst());
    }

    @Override
    public CompletableFuture<List<Server>> findServersByGroupName(String groupName) {
        ServerFilter filter = ServerFilter.ofGroupName(groupName);
        return networkCopySynchronizer.getAnsweringCopy().thenApply(copy -> findMatches(copy, filter));
    }

    @Override
    public CompletableFuture<List<Server>> findServers(ServerFilter filter) {
        return networkCopySynchronizer.getAnsweringCopy().thenApply(copy -> findMatches(copy, filter));
    }

    private static List<Server> findMatches(NetworkCopy copy, ServerFilter filter) {
        List<CopiedServer> matches = new ArrayList<>();
        for (CopiedServer server : copy.servers()) {
            if (matches(server, filter)) {
                matches.add(server);
            }
        }
        // A stable sort keeps the default order among equal values, as the Controller's ORDER BY does.
        if (filter.sortBy() != null) {
            matches.sort(sortOrder(filter.sortBy(), filter.sortOrder()));
        }
        return Collections.unmodifiableList(matches);
    }

    /**
     * Matches like the Controller's SQL: a server matches a type, name or tag of its group or persistent server, and
     * a server without a serverhost matches no serverhost filter.
     */
    private static boolean matches(CopiedServer server, ServerFilter filter) {
        // A server of a persistent server has no group id, and the filter's lists throw on contains(null).
        if (!filter.serverGroupIds().isEmpty()
                && (server.getServerGroupId() == null
                || !filter.serverGroupIds().contains(server.getServerGroupId()))) {
            return false;
        }
        if (!filter.states().isEmpty() && !filter.states().contains(server.getState())) {
            return false;
        }
        if (filter.serverhostId() != null && !filter.serverhostId().equals(server.findServerhostId().orElse(null))) {
            return false;
        }
        if (filter.persistentServerId() != null
                && !filter.persistentServerId().equals(server.getPersistentServerId())) {
            return false;
        }
        if (!filter.numericalIds().isEmpty() && !filter.numericalIds().contains(server.getNumericalId())) {
            return false;
        }
        return matchesBase(server.getGroup() != null ? server.getGroup() : server.getPersistentServer(), filter);
    }

    private static boolean matchesBase(@Nullable ServerBase base, ServerFilter filter) {
        if (!filter.types().isEmpty() && (base == null || !filter.types().contains(base.getType()))) {
            return false;
        }
        if (!filter.names().isEmpty() && (base == null || !filter.names().contains(base.getName()))) {
            return false;
        }
        if (!filter.tags().isEmpty() && (base == null || Collections.disjoint(filter.tags(), base.getTags()))) {
            return false;
        }
        return true;
    }

    private static Comparator<CopiedServer> sortOrder(String sortBy, String sortOrder) {
        Comparator<CopiedServer> ascending = switch (sortBy) {
            case "created_at" -> Comparator.comparingLong(CopiedServer::createdAtMicros);
            case "updated_at" -> Comparator.comparingLong(CopiedServer::updatedAtMicros);
            case "numerical_id" -> Comparator.comparingInt(CopiedServer::getNumericalId);
            case "state" -> Comparator.comparing(server -> server.getState().name());
            default -> throw new IllegalArgumentException("Unknown sort field " + sortBy);
        };
        return "desc".equals(sortOrder) ? ascending.reversed() : ascending;
    }
}
