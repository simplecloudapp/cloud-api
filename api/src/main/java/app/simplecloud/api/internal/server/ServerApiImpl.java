package app.simplecloud.api.internal.server;

import app.simplecloud.api.CloudApiException;
import app.simplecloud.api.CloudApiOptions;
import app.simplecloud.api.cache.QueryCache;
import app.simplecloud.api.internal.cache.ExactLookups;
import app.simplecloud.api.internal.cache.ServerCacheKeys;
import app.simplecloud.api.internal.web.ApiClients;
import app.simplecloud.api.internal.web.ApiErrors;
import app.simplecloud.api.internal.web.ControllerCalls;
import app.simplecloud.api.internal.web.Identifiers;
import app.simplecloud.api.server.Server;
import app.simplecloud.api.server.ServerApi;
import app.simplecloud.api.server.ServerQuery;
import app.simplecloud.api.server.UpdateServerRequest;
import app.simplecloud.api.web.ApiClient;
import app.simplecloud.api.web.ApiException;
import app.simplecloud.api.web.apis.ServersApi;
import app.simplecloud.api.web.models.ModelsDeletePropertiesRequest;
import app.simplecloud.api.web.models.ModelsDeletePropertiesResponse;
import app.simplecloud.api.web.models.ModelsPatchPropertiesRequest;
import app.simplecloud.api.web.models.ModelsPatchPropertiesResponse;
import app.simplecloud.api.web.models.ModelsPatchServerRequest;
import app.simplecloud.api.web.models.ModelsPatchServerResponse;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.concurrent.ForkJoinPool;

public class ServerApiImpl implements ServerApi {

    private final String networkId;
    private final ServersApi serversApi;
    private final ServerReader serverReader;
    private final EmptyServerListLog emptyServerListLog;
    private final QueryCache cache;
    private final ControllerCalls controller;

    public ServerApiImpl(CloudApiOptions options, QueryCache cache) {
        this(options, cache, ApiClients.create(options));
    }

    public ServerApiImpl(CloudApiOptions options, QueryCache cache, ApiClient httpClient) {
        this(options, cache, httpClient, ForkJoinPool.commonPool());
    }

    public ServerApiImpl(CloudApiOptions options, QueryCache cache, ApiClient httpClient, Executor executor) {
        this(options, cache, createServersApi(options, httpClient), executor);
    }

    private ServerApiImpl(CloudApiOptions options, QueryCache cache, ServersApi serversApi, Executor executor) {
        this.networkId = options.getNetworkId();
        this.serversApi = serversApi;
        this.serverReader = new ServerReader(serversApi, networkId);
        this.emptyServerListLog = new EmptyServerListLog(options);
        this.cache = cache;
        this.controller = new ControllerCalls(executor);
    }

    @Override
    public CompletableFuture<Server> getCurrentServer() {
        String serverId = System.getenv("SIMPLECLOUD_UNIQUE_ID");
        if (serverId == null || serverId.isEmpty()) {
            return CompletableFuture.failedFuture(
                    new IllegalStateException("SIMPLECLOUD_UNIQUE_ID environment variable is not set")
            );
        }
        return getServerById(serverId);
    }

    @Override
    public CompletableFuture<Server> getServerById(String id) {
        return findServerById(id).thenApply(server -> server.orElseThrow(
                () -> ApiErrors.notFound("Server with ID '" + id + "' not found")
        ));
    }

    @Override
    public CompletableFuture<Optional<Server>> findServerById(String id) {
        if (!Identifiers.isUuid(id)) {
            return CompletableFuture.completedFuture(Optional.empty());
        }
        return ExactLookups.findOne(
                cache,
                ServerCacheKeys.byId(id),
                () -> controller.call(() -> serverReader.findServerById(id))
        );
    }

    @Override
    public CompletableFuture<Server> getServerByNumericalId(String groupName, int numericalId) {
        return findServerByNumericalId(groupName, numericalId).thenApply(server -> server.orElseThrow(
                () -> ApiErrors.notFound("Server '" + groupName + "-" + numericalId + "' not found")
        ));
    }

    @Override
    public CompletableFuture<Optional<Server>> findServerByNumericalId(String groupName, int numericalId) {
        ServerListRequest request = ServerListRequest.withNumericalId(groupName, numericalId);
        return ExactLookups.findOne(cache, request.cacheKey(), () -> fetchServerByNumericalId(request, numericalId));
    }

    @Override
    public CompletableFuture<List<Server>> getServersByGroup(String groupName) {
        ServerListRequest request = ServerListRequest.inGroup(groupName);
        return cache.fetch(request.cacheKey(), () -> fetchServers(request));
    }

    @Override
    public CompletableFuture<List<Server>> getAllServers(@Nullable ServerQuery query) {
        ServerListRequest request = ServerListRequest.capture(query);
        CompletableFuture<List<Server>> servers = request.isExactLookup()
                ? ExactLookups.listMatches(cache, request.cacheKey(), () -> fetchServers(request))
                : cache.fetch(request.cacheKey(), () -> fetchServers(request));

        return servers.thenApply(found -> {
            if (found.isEmpty()) {
                emptyServerListLog.warnIfEnabled(request);
            }
            return found;
        });
    }

    private CompletableFuture<List<Server>> fetchServers(ServerListRequest request) {
        return controller.call(() -> serverReader.listServers(request));
    }

    private CompletableFuture<Server> fetchServerByNumericalId(ServerListRequest request, int numericalId) {
        return fetchServers(request).thenApply(servers -> servers.stream()
                .filter(server -> server.getNumericalId() == numericalId)
                .findFirst()
                .orElse(null));
    }

    @Override
    public CompletableFuture<Void> stopServer(String id) {
        return controller.run(() -> {
            serversApi.stopServer(networkId, id);
            invalidateServer(id);
        });
    }

    @Override
    public CompletableFuture<Server> updateServer(String id, UpdateServerRequest request) {
        return controller.call(() -> {
            Server server = patchServer(id, request);
            cache.set(ServerCacheKeys.byId(id), server);
            invalidateServerLookups();
            return server;
        });
    }

    private Server patchServer(String id, UpdateServerRequest request) throws ApiException {
        ModelsPatchServerRequest patch = ServerWriteMapper.mapPatchRequest(request);
        ModelsPatchServerResponse response = serversApi.patchServer(networkId, id, patch);
        if (response.getServer() == null) {
            throw new CloudApiException(
                    CloudApiException.Reason.UNKNOWN,
                    "Server update response did not contain server data"
            );
        }
        return new ServerImpl(response.getServer());
    }

    @Override
    public CompletableFuture<Map<String, Object>> updateServerProperties(String id, Map<String, Object> properties) {
        return controller.call(() -> {
            ModelsPatchPropertiesRequest request = new ModelsPatchPropertiesRequest().properties(properties);
            ModelsPatchPropertiesResponse response = serversApi.patchServerProperties(networkId, id, request);
            invalidateServer(id);
            return Objects.requireNonNullElseGet(response.getProperties(), HashMap::new);
        });
    }

    @Override
    public CompletableFuture<Map<String, Object>> deleteServerProperties(String id, List<String> keys) {
        return controller.call(() -> {
            ModelsDeletePropertiesRequest request = new ModelsDeletePropertiesRequest().keys(keys);
            ModelsDeletePropertiesResponse response = serversApi.deleteServerProperties(networkId, id, request);
            invalidateServer(id);
            return Objects.requireNonNullElseGet(response.getProperties(), HashMap::new);
        });
    }

    private void invalidateServer(String id) {
        cache.invalidate(ServerCacheKeys.byId(id));
        invalidateServerLookups();
    }

    private void invalidateServerLookups() {
        ServerCacheKeys.LOOKUPS.forEach(cache::invalidateAll);
    }

    private static ServersApi createServersApi(CloudApiOptions options, ApiClient httpClient) {
        ServersApi serversApi = new ServersApi(httpClient);
        serversApi.setCustomBaseUrl(options.getControllerUrl());
        return serversApi;
    }
}
