package app.simplecloud.api.internal.server;

import app.simplecloud.api.base.ServerBase;
import app.simplecloud.api.internal.networkcopy.ListFilters;
import app.simplecloud.api.internal.networkcopy.NetworkContents;
import app.simplecloud.api.server.Server;
import org.jetbrains.annotations.Nullable;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;

/** Reads servers from the network copy. Filters and sorts like the controller. */
final class NetworkCopyServerReader implements ServerReader {

    private final NetworkContents contents;

    NetworkCopyServerReader(NetworkContents contents) {
        this.contents = contents;
    }

    @Override
    public CompletableFuture<Optional<Server>> findServerById(String id) {
        Server server = contents.findServer(id);
        return CompletableFuture.completedFuture(Optional.ofNullable(server));
    }

    @Override
    public CompletableFuture<Optional<Server>> findServerByNumericalId(String groupName, int numericalId) {
        for (ServerImpl server : contents.getServers()) {
            if (server.getNumericalId() == numericalId && hasBaseName(server, groupName)) {
                return CompletableFuture.completedFuture(Optional.of(server));
            }
        }
        return CompletableFuture.completedFuture(Optional.empty());
    }

    private static boolean hasBaseName(Server server, String name) {
        ServerBase base = findBase(server);
        return base != null && base.getName().equals(name);
    }

    @Override
    public CompletableFuture<List<Server>> listServers(ServerListRequest request) {
        List<Server> servers = new ArrayList<>();
        for (ServerImpl server : contents.getServers()) {
            if (matchesServerFilters(server, request) && matchesBaseFilters(server, request)) {
                servers.add(server);
            }
        }
        if (request.sortBy() != null) {
            servers.sort(createOrder(request.sortBy(), request.sortOrder()));
        }
        return CompletableFuture.completedFuture(Collections.unmodifiableList(servers));
    }

    private static boolean matchesServerFilters(ServerImpl server, ServerListRequest request) {
        return ListFilters.allows(request.states(), server.getState())
                && ListFilters.allows(request.numericalIds(), server.getNumericalId())
                && ListFilters.allowsId(request.serverGroupIds(), server.getServerGroupId())
                && ListFilters.allowsId(request.persistentServerId(), server.getPersistentServerId())
                && ListFilters.allowsId(request.serverhostId(), server.getServerhostIdOrNull());
    }

    /** The filters for groups also search persistent servers. */
    private static boolean matchesBaseFilters(Server server, ServerListRequest request) {
        ServerBase base = findBase(server);
        if (base == null) {
            return !request.hasBaseFilter();
        }
        return ListFilters.allows(request.serverGroupNames(), base.getName())
                && ListFilters.allows(request.serverGroupTypes(), base.getType())
                && ListFilters.allowsAny(request.serverGroupTags(), base.getTags());
    }

    private static @Nullable ServerBase findBase(Server server) {
        return server.getGroup() != null ? server.getGroup() : server.getPersistentServer();
    }

    private static Comparator<Server> createOrder(String sortBy, @Nullable String sortOrder) {
        Comparator<Server> ascending = switch (sortBy) {
            case "created_at" -> Comparator.comparing(server -> Instant.parse(server.getCreatedAt()));
            case "updated_at" -> Comparator.comparing(server -> Instant.parse(server.getUpdatedAt()));
            case "numerical_id" -> Comparator.comparingInt(Server::getNumericalId);
            case "state" -> Comparator.comparing(server -> server.getState().name());
            default -> throw new IllegalArgumentException("Cannot sort servers by " + sortBy);
        };
        return "desc".equals(sortOrder) ? ascending.reversed() : ascending;
    }
}
