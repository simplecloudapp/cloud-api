package app.simplecloud.api.internal.server;

import app.simplecloud.api.server.Server;
import app.simplecloud.api.web.ApiException;
import app.simplecloud.api.web.apis.ServersApi;
import app.simplecloud.api.web.models.ModelsListServersResponse;
import app.simplecloud.api.web.models.ModelsServerSummary;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.stream.Collectors;

/** Reads servers from the controller, without the cache. Every method blocks until it answers. */
final class HttpServerReader {

    private final ServersApi serversApi;
    private final String networkId;

    HttpServerReader(ServersApi serversApi, String networkId) {
        this.serversApi = serversApi;
        this.networkId = networkId;
    }

    List<Server> listServers(ServerListRequest request) throws ApiException {
        ModelsListServersResponse response = serversApi.listServers(
                networkId,
                null,
                joinOrNull(request.serverGroupIds()),
                joinOrNull(request.states()),
                request.serverhostId(),
                request.persistentServerId(),
                joinOrNull(request.serverGroupTypes()),
                joinOrNull(request.serverGroupNames()),
                joinOrNull(request.serverGroupTags()),
                joinOrNull(request.numericalIds()),
                request.sortBy(),
                request.sortOrder(),
                null,
                null
        );
        return extractSummaries(response).stream()
                .<Server>map(ServerImpl::new)
                .toList();
    }

    @Nullable Server findServerById(String id) throws ApiException {
        ModelsListServersResponse response = serversApi.listServers(
                networkId, id, null, null, null, null, null, null, null, null, null, null, null, null
        );
        for (ModelsServerSummary summary : extractSummaries(response)) {
            if (id.equals(summary.getServerId())) {
                return new ServerImpl(summary);
            }
        }
        return null;
    }

    @Nullable Server findServerByNumericalId(String groupName, int numericalId) throws ApiException {
        // A null filter would be left out, and the controller would search all groups.
        String groupNameFilter = String.valueOf(groupName);
        ModelsListServersResponse response = serversApi.listServers(
                networkId,
                null,
                null,
                null,
                null,
                null,
                null,
                groupNameFilter,
                null,
                String.valueOf(numericalId),
                null,
                null,
                null,
                null
        );
        for (ModelsServerSummary summary : extractSummaries(response)) {
            Server server = new ServerImpl(summary);
            if (server.getNumericalId() == numericalId) {
                return server;
            }
        }
        return null;
    }

    private static List<ModelsServerSummary> extractSummaries(ModelsListServersResponse response) {
        List<ModelsServerSummary> servers = response.getServers();
        return servers != null ? servers : List.of();
    }

    /** Returns null for an empty list too, so the request leaves the filter out. */
    private static @Nullable String joinOrNull(@Nullable List<?> values) {
        if (values == null || values.isEmpty()) {
            return null;
        }
        return values.stream().map(String::valueOf).collect(Collectors.joining(","));
    }
}
