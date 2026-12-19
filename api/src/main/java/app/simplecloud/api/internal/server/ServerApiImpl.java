package app.simplecloud.api.internal.server;

import app.simplecloud.api.CloudApiException;
import app.simplecloud.api.CloudApiOptions;
import app.simplecloud.api.cache.QueryCache;
import app.simplecloud.api.cache.QueryKey;
import app.simplecloud.api.internal.networkcopy.NetworkCopy;
import app.simplecloud.api.internal.networkcopy.ReadMode;
import app.simplecloud.api.internal.networkcopy.RevisionHeaders;
import app.simplecloud.api.internal.networkcopy.StateRevision;
import app.simplecloud.api.internal.query.QueryChecks;
import app.simplecloud.api.internal.query.ServerFilters;
import app.simplecloud.api.internal.query.ServerReadApi;
import app.simplecloud.api.internal.values.ReadOnlyValues;
import app.simplecloud.api.internal.web.ApiErrors;
import app.simplecloud.api.internal.web.HttpServerMapper;
import app.simplecloud.api.internal.web.Identifiers;
import app.simplecloud.api.server.Server;
import app.simplecloud.api.server.ServerApi;
import app.simplecloud.api.server.ServerQuery;
import app.simplecloud.api.server.UpdateServerRequest;
import app.simplecloud.api.web.ApiException;
import app.simplecloud.api.web.ApiClient;
import app.simplecloud.api.web.ApiResponse;
import app.simplecloud.api.web.apis.ServersApi;
import app.simplecloud.api.web.models.ModelsDeletePropertiesRequest;
import app.simplecloud.api.web.models.ModelsDeletePropertiesResponse;
import app.simplecloud.api.web.models.ModelsPatchPropertiesRequest;
import app.simplecloud.api.web.models.ModelsPatchPropertiesResponse;
import app.simplecloud.api.web.models.ModelsPatchServerRequest;
import app.simplecloud.api.web.models.ModelsPatchServerResponse;
import org.jetbrains.annotations.Nullable;

import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;

public class ServerApiImpl implements ServerApi {
    private final CloudApiOptions options;
    private final ServersApi serversApi;
    private final QueryCache cache;
    private final Executor executor;
    private final NetworkCopy networkCopy;
    private final HttpServerReadApi httpReadApi;

    public ServerApiImpl(CloudApiOptions options,
                         QueryCache cache,
                         ApiClient httpClient,
                         Executor executor,
                         NetworkCopy networkCopy) {
        this.options = options;
        this.cache = cache;
        this.serversApi = createServersApi(options, httpClient);
        this.executor = executor;
        this.networkCopy = networkCopy;
        this.httpReadApi = new HttpServerReadApi(options, serversApi, cache, executor);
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
        return awaitServerReader().thenCompose(reader -> reader.findServerById(id));
    }

    @Override
    public CompletableFuture<Server> getServerByNumericalId(String groupName, int numericalId) {
        return findServerByNumericalId(groupName, numericalId).thenApply(server -> server.orElseThrow(
                () -> ApiErrors.notFound("Server '" + groupName + "-" + numericalId + "' not found")
        ));
    }

    @Override
    public CompletableFuture<Optional<Server>> findServerByNumericalId(String groupName, int numericalId) {
        try {
            QueryChecks.checkGroupName(groupName);
        } catch (CloudApiException refusal) {
            return CompletableFuture.failedFuture(refusal);
        }
        return awaitServerReader().thenCompose(reader -> reader.findServerByNumericalId(groupName, numericalId));
    }

    @Override
    public CompletableFuture<List<Server>> getServersByGroup(String groupName) {
        try {
            QueryChecks.checkGroupName(groupName);
        } catch (CloudApiException refusal) {
            return CompletableFuture.failedFuture(refusal);
        }
        return awaitServerReader().thenCompose(reader -> reader.listServersByGroup(groupName));
    }

    @Override
    public CompletableFuture<List<Server>> getAllServers(@Nullable ServerQuery query) {
        try {
            QueryChecks.checkServerQuery(query);
        } catch (CloudApiException refusal) {
            return CompletableFuture.failedFuture(refusal);
        }
        ServerFilters filters = query == null ? null : ServerFilters.copyOf(query);
        return awaitServerReader().thenCompose(reader -> reader.listServers(filters));
    }

    private CompletableFuture<ServerReadApi> awaitServerReader() {
        return networkCopy.awaitReadMode().thenApply(this::selectServerReadApi);
    }

    private ServerReadApi selectServerReadApi(ReadMode mode) {
        return switch (mode) {
            case HTTP -> httpReadApi;
            case LOCAL -> networkCopy;
        };
    }

    private static ServersApi createServersApi(CloudApiOptions options, ApiClient httpClient) {
        ServersApi serversApi = new ServersApi(httpClient);
        serversApi.setCustomBaseUrl(options.getControllerUrl());
        return serversApi;
    }

    @Override
    public CompletableFuture<Void> stopServer(String id) {
        return CompletableFuture.runAsync(() -> {
            try {
                StateRevision revision = requestServerStop(id);
                networkCopy.awaitWriteRevision(revision);
                invalidateServerCache(id);
            } catch (ApiException e) {
                throw ApiErrors.from(e);
            }
        }, executor);
    }

    private @Nullable StateRevision requestServerStop(String id) throws ApiException {
        var response = serversApi.stopServerWithHttpInfo(options.getNetworkId(), id);
        return RevisionHeaders.read(response);
    }

    @Override
    public CompletableFuture<Server> updateServer(String id, UpdateServerRequest request) {
        return CompletableFuture.supplyAsync(() -> {
            try {
                var response = requestServerUpdate(id, request);
                StateRevision revision = RevisionHeaders.read(response);
                networkCopy.awaitWriteRevision(revision);

                Server server = readUpdatedServer(response.getData());
                updateServerCache(id, server);
                return server;
            } catch (ApiException e) {
                throw ApiErrors.from(e);
            }
        }, executor);
    }

    private ApiResponse<ModelsPatchServerResponse> requestServerUpdate(
            String id, UpdateServerRequest request
    ) throws ApiException {
        ModelsPatchServerRequest patchRequest = new ModelsPatchServerRequest();
        patchRequest.setMaxMemory(request.getMaxMemory());
        patchRequest.setMaxPlayers(request.getMaxPlayers());
        patchRequest.setMinMemory(request.getMinMemory());
        patchRequest.setProperties(request.getProperties());
        if (request.getState() != null) {
            patchRequest.setState(ModelsPatchServerRequest.StateEnum.valueOf(request.getState().name()));
        }
        return serversApi.patchServerWithHttpInfo(options.getNetworkId(), id, patchRequest);
    }

    private static Server readUpdatedServer(ModelsPatchServerResponse response) {
        if (response.getServer() == null) {
            throw new CloudApiException(
                    CloudApiException.Reason.UNKNOWN,
                    "Server update response did not contain server data"
            );
        }
        return HttpServerMapper.fromSummary(response.getServer());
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
    public CompletableFuture<Map<String, Object>> updateServerProperties(String id, Map<String, Object> properties) {
        return CompletableFuture.supplyAsync(() -> {
            try {
                var response = requestServerPropertyUpdate(id, properties);
                StateRevision revision = RevisionHeaders.read(response);
                networkCopy.awaitWriteRevision(revision);

                var data = response.getData();
                invalidateServerCache(id);
                return ReadOnlyValues.copyMapOrEmpty(data.getProperties());
            } catch (ApiException e) {
                throw ApiErrors.from(e);
            }
        }, executor);
    }

    private ApiResponse<ModelsPatchPropertiesResponse> requestServerPropertyUpdate(
            String id, Map<String, Object> properties
    ) throws ApiException {
        ModelsPatchPropertiesRequest request = new ModelsPatchPropertiesRequest();
        request.setProperties(properties);
        return serversApi.patchServerPropertiesWithHttpInfo(options.getNetworkId(), id, request);
    }

    @Override
    public CompletableFuture<Map<String, Object>> deleteServerProperties(String id, List<String> keys) {
        return CompletableFuture.supplyAsync(() -> {
            try {
                var response = requestServerPropertyDeletion(id, keys);
                StateRevision revision = RevisionHeaders.read(response);
                networkCopy.awaitWriteRevision(revision);

                var data = response.getData();
                invalidateServerCache(id);
                return ReadOnlyValues.copyMapOrEmpty(data.getProperties());
            } catch (ApiException e) {
                throw ApiErrors.from(e);
            }
        }, executor);
    }

    private ApiResponse<ModelsDeletePropertiesResponse> requestServerPropertyDeletion(
            String id, List<String> keys
    ) throws ApiException {
        ModelsDeletePropertiesRequest request = new ModelsDeletePropertiesRequest();
        request.setKeys(keys);
        return serversApi.deleteServerPropertiesWithHttpInfo(options.getNetworkId(), id, request);
    }

    private void updateServerCache(String id, Server server) {
        cache.set(QueryKey.of("server", id), server);
        invalidateServerLists();
    }

    private void invalidateServerCache(String id) {
        cache.invalidate(QueryKey.of("server", id));
        invalidateServerLists();
    }

    private void invalidateServerLists() {
        cache.invalidateAll(QueryKey.of("servers"));
        cache.invalidateAll(QueryKey.of("server", "numerical"));
    }
}
