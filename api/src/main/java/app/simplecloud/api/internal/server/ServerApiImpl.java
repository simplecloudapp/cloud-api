package app.simplecloud.api.internal.server;

import app.simplecloud.api.CloudApiException;
import app.simplecloud.api.CloudApiOptions;
import app.simplecloud.api.cache.QueryCache;
import app.simplecloud.api.internal.cache.ServerCacheKeys;
import app.simplecloud.api.internal.networkcopy.NetworkCopy;
import app.simplecloud.api.internal.web.ApiErrors;
import app.simplecloud.api.internal.web.CollectionCopies;
import app.simplecloud.api.internal.web.ControllerRequestRunner;
import app.simplecloud.api.internal.web.FilterChecks;
import app.simplecloud.api.internal.web.Identifiers;
import app.simplecloud.api.server.Server;
import app.simplecloud.api.server.ServerApi;
import app.simplecloud.api.server.ServerQuery;
import app.simplecloud.api.server.UpdateServerRequest;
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

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;

public class ServerApiImpl implements ServerApi {

    private final String networkId;
    private final ServersApi serversApi;
    private final ServerReader cachedServerReader;
    private final EmptyServerListLog emptyServerListLog;
    private final QueryCache cache;
    private final NetworkCopy networkCopy;
    private final ControllerRequestRunner requestRunner;

    public ServerApiImpl(
            CloudApiOptions options,
            QueryCache cache,
            NetworkCopy networkCopy,
            ApiClient apiClient,
            Executor executor
    ) {
        this.networkId = options.getNetworkId();
        this.serversApi = new ServersApi(apiClient);
        this.emptyServerListLog = new EmptyServerListLog(options);
        this.cache = cache;
        this.networkCopy = networkCopy;
        this.requestRunner = new ControllerRequestRunner(executor);
        HttpServerReader httpServerReader = new HttpServerReader(serversApi, networkId);
        this.cachedServerReader = new CachedServerReader(cache, httpServerReader, requestRunner);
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
                () -> ApiErrors.createNotFound("Server with ID '" + id + "' not found")
        ));
    }

    @Override
    public CompletableFuture<Optional<Server>> findServerById(String id) {
        if (!Identifiers.isUuid(id)) {
            return CompletableFuture.completedFuture(Optional.empty());
        }
        return selectReader().thenCompose(reader -> reader.findServerById(id));
    }

    @Override
    public CompletableFuture<Server> getServerByNumericalId(String groupName, int numericalId) {
        return findServerByNumericalId(groupName, numericalId).thenApply(server -> server.orElseThrow(
                () -> ApiErrors.createNotFound("Server '" + groupName + "-" + numericalId + "' not found")
        ));
    }

    @Override
    public CompletableFuture<Optional<Server>> findServerByNumericalId(String groupName, int numericalId) {
        try {
            FilterChecks.checkName("group name", groupName);
        } catch (CloudApiException invalidName) {
            return CompletableFuture.failedFuture(invalidName);
        }
        return selectReader().thenCompose(reader -> reader.findServerByNumericalId(groupName, numericalId));
    }

    @Override
    public CompletableFuture<List<Server>> getServersByGroup(String groupName) {
        ServerListRequest request;
        try {
            request = ServerListRequest.createForGroup(groupName);
        } catch (CloudApiException invalidName) {
            return CompletableFuture.failedFuture(invalidName);
        }
        return listServers(request);
    }

    @Override
    public CompletableFuture<List<Server>> getAllServers(@Nullable ServerQuery query) {
        ServerListRequest request;
        try {
            request = ServerListRequest.capture(query);
        } catch (CloudApiException invalidFilter) {
            return CompletableFuture.failedFuture(invalidFilter);
        }
        return listServersAndWarnIfEmpty(request);
    }

    private CompletableFuture<List<Server>> listServersAndWarnIfEmpty(ServerListRequest request) {
        return listServers(request).thenApply(servers -> {
            if (servers.isEmpty()) {
                emptyServerListLog.warnIfEnabled(request);
            }
            return servers;
        });
    }

    private CompletableFuture<List<Server>> listServers(ServerListRequest request) {
        return selectReader().thenCompose(reader -> reader.listServers(request));
    }

    @Override
    public CompletableFuture<Void> stopServer(String id) {
        return requestRunner.run(() -> {
            ApiResponse<?> response = serversApi.stopServerWithHttpInfo(networkId, id);
            makeWriteVisible(id, response);
        });
    }

    @Override
    public CompletableFuture<Server> updateServer(String id, UpdateServerRequest request) {
        return requestRunner.call(() -> {
            ModelsPatchServerRequest patch = ServerPatchMapper.mapPatchRequest(request);
            ApiResponse<ModelsPatchServerResponse> response = serversApi.patchServerWithHttpInfo(networkId, id, patch);
            makeWriteVisible(id, response);
            Server server = mapPatchedServer(response.getData());
            cache.set(ServerCacheKeys.createIdKey(id), server);
            return server;
        });
    }

    private static Server mapPatchedServer(ModelsPatchServerResponse response) {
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
        Map<String, Object> submittedProperties = CollectionCopies.copyMap(properties);
        return requestRunner.call(() -> {
            ModelsPatchPropertiesRequest request = new ModelsPatchPropertiesRequest().properties(submittedProperties);
            ApiResponse<ModelsPatchPropertiesResponse> response =
                    serversApi.patchServerPropertiesWithHttpInfo(networkId, id, request);
            makeWriteVisible(id, response);
            return CollectionCopies.copyMapOrEmpty(response.getData().getProperties());
        });
    }

    @Override
    public CompletableFuture<Map<String, Object>> deleteServerProperties(String id, List<String> keys) {
        List<String> submittedKeys = CollectionCopies.copyList(keys);
        return requestRunner.call(() -> {
            ModelsDeletePropertiesRequest request = new ModelsDeletePropertiesRequest().keys(submittedKeys);
            ApiResponse<ModelsDeletePropertiesResponse> response =
                    serversApi.deleteServerPropertiesWithHttpInfo(networkId, id, request);
            makeWriteVisible(id, response);
            return CollectionCopies.copyMapOrEmpty(response.getData().getProperties());
        });
    }

    private void makeWriteVisible(String id, ApiResponse<?> response) {
        networkCopy.catchUpWithWrite(response);
        cache.invalidate(ServerCacheKeys.createIdKey(id));
        ServerCacheKeys.OUTDATED_BY_CHANGE.forEach(cache::invalidateAll);
    }

    private CompletableFuture<ServerReader> selectReader() {
        return networkCopy.findContentsAfterStart()
                .thenApply(contents -> contents != null ? new NetworkCopyServerReader(contents) : cachedServerReader);
    }
}
