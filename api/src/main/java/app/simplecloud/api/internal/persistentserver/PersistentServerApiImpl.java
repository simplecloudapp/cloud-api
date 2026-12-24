package app.simplecloud.api.internal.persistentserver;

import app.simplecloud.api.CloudApiOptions;
import app.simplecloud.api.blueprint.CreateBlueprintRequest;
import app.simplecloud.api.cache.QueryCache;
import app.simplecloud.api.group.WorkflowsConfig;
import app.simplecloud.api.internal.blueprint.BlueprintWriter;
import app.simplecloud.api.internal.cache.PersistentServerCacheKeys;
import app.simplecloud.api.internal.config.RequestConfigMapper;
import app.simplecloud.api.internal.config.RequestDefaults;
import app.simplecloud.api.internal.web.ApiErrors;
import app.simplecloud.api.internal.web.ControllerRequestRunner;
import app.simplecloud.api.internal.web.Identifiers;
import app.simplecloud.api.internal.web.CollectionCopies;
import app.simplecloud.api.persistentserver.CreatePersistentServerRequest;
import app.simplecloud.api.persistentserver.PersistentServer;
import app.simplecloud.api.persistentserver.PersistentServerApi;
import app.simplecloud.api.persistentserver.PersistentServerQuery;
import app.simplecloud.api.persistentserver.UpdatePersistentServerRequest;
import app.simplecloud.api.web.ApiClient;
import app.simplecloud.api.web.ApiException;
import app.simplecloud.api.web.apis.PersistentServersApi;
import app.simplecloud.api.web.models.ModelsCreatePersistentServerRequest;
import app.simplecloud.api.web.models.ModelsCreatePersistentServerResponse;
import app.simplecloud.api.web.models.ModelsDeletePropertiesRequest;
import app.simplecloud.api.web.models.ModelsDeletePropertiesResponse;
import app.simplecloud.api.web.models.ModelsPatchPersistentServerRequest;
import app.simplecloud.api.web.models.ModelsPatchPropertiesRequest;
import app.simplecloud.api.web.models.ModelsPatchPropertiesResponse;
import app.simplecloud.api.web.models.ModelsUpdatePersistentServerResponse;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;

public class PersistentServerApiImpl implements PersistentServerApi {

    private final String networkId;
    private final PersistentServersApi persistentServersApi;
    private final HttpPersistentServerReader httpPersistentServerReader;
    private final CachedPersistentServerReader cachedPersistentServerReader;
    private final BlueprintWriter blueprintWriter;
    private final QueryCache cache;
    private final ControllerRequestRunner requestRunner;

    public PersistentServerApiImpl(CloudApiOptions options,
                                   QueryCache cache,
                                   ApiClient apiClient,
                                   BlueprintWriter blueprintWriter,
                                   Executor executor) {
        this(
                options,
                cache,
                new PersistentServersApi(apiClient),
                blueprintWriter,
                executor
        );
    }

    PersistentServerApiImpl(CloudApiOptions options,
                            QueryCache cache,
                            PersistentServersApi persistentServersApi,
                            BlueprintWriter blueprintWriter,
                            Executor executor) {
        this.networkId = options.getNetworkId();
        this.persistentServersApi = persistentServersApi;
        this.blueprintWriter = blueprintWriter;
        this.cache = cache;
        this.requestRunner = new ControllerRequestRunner(executor);
        this.httpPersistentServerReader = new HttpPersistentServerReader(persistentServersApi, networkId);
        this.cachedPersistentServerReader = new CachedPersistentServerReader(cache, httpPersistentServerReader, requestRunner);
    }

    @Override
    public CompletableFuture<PersistentServer> getPersistentServerById(String id) {
        return findPersistentServerById(id).thenApply(persistentServer -> persistentServer.orElseThrow(
                () -> ApiErrors.createNotFound("Persistent server with ID '" + id + "' not found")
        ));
    }

    @Override
    public CompletableFuture<Optional<PersistentServer>> findPersistentServerById(String id) {
        if (!Identifiers.isUuid(id)) {
            return CompletableFuture.completedFuture(Optional.empty());
        }
        return cachedPersistentServerReader.findPersistentServerById(id);
    }

    @Override
    public CompletableFuture<PersistentServer> getPersistentServerByName(String name) {
        return findPersistentServerByName(name).thenApply(persistentServer -> persistentServer.orElseThrow(
                () -> ApiErrors.createNotFound("Persistent server '" + name + "' not found")
        ));
    }

    @Override
    public CompletableFuture<Optional<PersistentServer>> findPersistentServerByName(String name) {
        return cachedPersistentServerReader.findPersistentServerByName(name);
    }

    @Override
    public CompletableFuture<List<PersistentServer>> getAllPersistentServers(@Nullable PersistentServerQuery query) {
        PersistentServerListRequest request = PersistentServerListRequest.capture(query);
        return cachedPersistentServerReader.listPersistentServers(request);
    }

    @Override
    public CompletableFuture<PersistentServer> createPersistentServer(CreatePersistentServerRequest request) {
        return requestRunner.call(() -> validateAndCreatePersistentServer(request));
    }

    private PersistentServer validateAndCreatePersistentServer(
            CreatePersistentServerRequest request
    ) throws ApiException {
        WorkflowsConfig workflows = RequestDefaults.applyWorkflowDefaults(request.getWorkflows());
        CreateBlueprintRequest inlineBlueprint = RequestDefaults.applyInlineBlueprintDefaults(
                request.getCreateBlueprint(),
                workflows
        );

        // Reject invalid input while there is nothing to roll back.
        ModelsCreatePersistentServerRequest serverRequest =
                PersistentServerHttpMapper.mapCreateRequest(request, workflows);
        RequestConfigMapper.validateInlineBlueprintSource(inlineBlueprint, request.getSource());

        ModelsCreatePersistentServerResponse response;
        if (inlineBlueprint == null) {
            response = persistentServersApi.createPersistentServer(networkId, serverRequest);
        } else {
            response = createPersistentServerWithBlueprint(serverRequest, inlineBlueprint);
        }

        invalidatePersistentServer(response.getPersistentServerId());
        return PersistentServerHttpMapper.mapCreatedPersistentServer(response);
    }

    private ModelsCreatePersistentServerResponse createPersistentServerWithBlueprint(
            ModelsCreatePersistentServerRequest serverRequest,
            CreateBlueprintRequest inlineBlueprint
    ) throws ApiException {
        String blueprintId = blueprintWriter.createBlueprint(serverRequest.getName(), inlineBlueprint);
        serverRequest.setSource(RequestConfigMapper.mapBlueprintSource(blueprintId));
        try {
            return persistentServersApi.createPersistentServer(networkId, serverRequest);
        } catch (ApiException createFailure) {
            blueprintWriter.deleteAfterFailedCreation(blueprintId, "persistent server", createFailure);
            throw createFailure;
        }
    }

    @Override
    public CompletableFuture<PersistentServer> updatePersistentServer(String id, UpdatePersistentServerRequest request) {
        return requestRunner.call(() -> {
            ModelsPatchPersistentServerRequest patch = PersistentServerHttpMapper.mapPatchRequest(request);
            ModelsUpdatePersistentServerResponse response = persistentServersApi.patchPersistentServer(networkId, id, patch);
            PersistentServer persistentServer = PersistentServerHttpMapper.mapUpdatedPersistentServer(response);

            invalidatePersistentServer(id);
            cache.set(PersistentServerCacheKeys.createIdKey(id), persistentServer);
            return persistentServer;
        });
    }

    @Override
    public CompletableFuture<Void> deletePersistentServer(String id) {
        return requestRunner.run(() -> {
            String blueprintId = httpPersistentServerReader.findPersistentServerBlueprintId(id);

            persistentServersApi.deletePersistentServer(networkId, id);
            invalidatePersistentServer(id);

            if (blueprintId != null) {
                // If this fails the caller gets the error, but the persistent server stays deleted.
                blueprintWriter.deleteIfUnused(blueprintId);
            }
        });
    }

    @Override
    public CompletableFuture<Map<String, Object>> updatePersistentServerProperties(String id, Map<String, Object> properties) {
        Map<String, Object> submittedProperties = CollectionCopies.copyMap(properties);
        return requestRunner.call(() -> {
            ModelsPatchPropertiesRequest request = new ModelsPatchPropertiesRequest().properties(submittedProperties);
            ModelsPatchPropertiesResponse response = persistentServersApi.patchPersistentServerProperties(
                    networkId,
                    id,
                    request
            );
            invalidatePersistentServer(id);
            return Objects.requireNonNullElseGet(response.getProperties(), HashMap::new);
        });
    }

    @Override
    public CompletableFuture<Map<String, Object>> deletePersistentServerProperties(String id, List<String> keys) {
        List<String> submittedKeys = CollectionCopies.copyList(keys);
        return requestRunner.call(() -> {
            ModelsDeletePropertiesRequest request = new ModelsDeletePropertiesRequest().keys(submittedKeys);
            ModelsDeletePropertiesResponse response = persistentServersApi.deletePersistentServerProperties(
                    networkId,
                    id,
                    request
            );
            invalidatePersistentServer(id);
            return Objects.requireNonNullElseGet(response.getProperties(), HashMap::new);
        });
    }

    private void invalidatePersistentServer(String id) {
        cache.invalidate(PersistentServerCacheKeys.createIdKey(id));
        PersistentServerCacheKeys.OUTDATED_BY_CHANGE.forEach(cache::invalidateAll);
    }
}
