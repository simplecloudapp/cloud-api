package app.simplecloud.api.internal.persistentserver;

import app.simplecloud.api.CloudApiOptions;
import app.simplecloud.api.blueprint.CreateBlueprintRequest;
import app.simplecloud.api.cache.QueryCache;
import app.simplecloud.api.group.SourceConfig;
import app.simplecloud.api.group.WorkflowsConfig;
import app.simplecloud.api.internal.blueprint.InlineBlueprintSupport;
import app.simplecloud.api.internal.cache.ExactLookups;
import app.simplecloud.api.internal.cache.PersistentServerCacheKeys;
import app.simplecloud.api.internal.create.CreateRequestDefaults;
import app.simplecloud.api.internal.web.ApiClients;
import app.simplecloud.api.internal.web.ApiErrors;
import app.simplecloud.api.internal.web.ConfigRequestMapper;
import app.simplecloud.api.internal.web.ControllerCalls;
import app.simplecloud.api.internal.web.Identifiers;
import app.simplecloud.api.persistentserver.CreatePersistentServerRequest;
import app.simplecloud.api.persistentserver.PersistentServer;
import app.simplecloud.api.persistentserver.PersistentServerApi;
import app.simplecloud.api.persistentserver.PersistentServerQuery;
import app.simplecloud.api.persistentserver.UpdatePersistentServerRequest;
import app.simplecloud.api.web.ApiClient;
import app.simplecloud.api.web.ApiException;
import app.simplecloud.api.web.apis.BlueprintsApi;
import app.simplecloud.api.web.apis.PersistentServersApi;
import app.simplecloud.api.web.models.ModelsCreatePersistentServerRequest;
import app.simplecloud.api.web.models.ModelsCreatePersistentServerResponse;
import app.simplecloud.api.web.models.ModelsDeletePropertiesRequest;
import app.simplecloud.api.web.models.ModelsDeletePropertiesResponse;
import app.simplecloud.api.web.models.ModelsPatchPersistentServerRequest;
import app.simplecloud.api.web.models.ModelsPatchPropertiesRequest;
import app.simplecloud.api.web.models.ModelsPatchPropertiesResponse;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.concurrent.ForkJoinPool;

public class PersistentServerApiImpl implements PersistentServerApi {

    private final String networkId;
    private final PersistentServersApi persistentServersApi;
    private final PersistentServerReader persistentServerReader;
    private final PersistentServerWriteMapper writeMapper;
    private final InlineBlueprintSupport inlineBlueprintSupport;
    private final CreateRequestDefaults createRequestDefaults = new CreateRequestDefaults();
    private final QueryCache cache;
    private final ControllerCalls controller;
    private final Executor executor;

    public PersistentServerApiImpl(CloudApiOptions options, QueryCache cache) {
        this(options, cache, ApiClients.create(options));
    }

    public PersistentServerApiImpl(CloudApiOptions options, QueryCache cache, ApiClient httpClient) {
        this(options, cache, httpClient, ForkJoinPool.commonPool());
    }

    public PersistentServerApiImpl(CloudApiOptions options, QueryCache cache, ApiClient httpClient, Executor executor) {
        this(
                options,
                cache,
                createPersistentServersApi(options, httpClient),
                new InlineBlueprintSupport(options, createBlueprintsApi(options, httpClient)),
                executor
        );
    }

    PersistentServerApiImpl(CloudApiOptions options,
                            QueryCache cache,
                            PersistentServersApi persistentServersApi,
                            BlueprintsApi blueprintsApi) {
        this(options, cache, persistentServersApi, new InlineBlueprintSupport(options, blueprintsApi), ForkJoinPool.commonPool());
    }

    PersistentServerApiImpl(CloudApiOptions options,
                            QueryCache cache,
                            PersistentServersApi persistentServersApi,
                            BlueprintsApi blueprintsApi,
                            InlineBlueprintSupport.ServerUrlResolver serverUrlResolver) {
        this(
                options,
                cache,
                persistentServersApi,
                new InlineBlueprintSupport(options, blueprintsApi, serverUrlResolver),
                ForkJoinPool.commonPool()
        );
    }

    private PersistentServerApiImpl(CloudApiOptions options,
                                    QueryCache cache,
                                    PersistentServersApi persistentServersApi,
                                    InlineBlueprintSupport inlineBlueprintSupport,
                                    Executor executor) {
        this.networkId = options.getNetworkId();
        this.persistentServersApi = persistentServersApi;
        this.persistentServerReader = new PersistentServerReader(persistentServersApi, networkId);
        this.writeMapper = new PersistentServerWriteMapper(createRequestDefaults);
        this.inlineBlueprintSupport = inlineBlueprintSupport;
        this.cache = cache;
        this.controller = new ControllerCalls(executor);
        this.executor = executor;
    }

    @Override
    public CompletableFuture<PersistentServer> getPersistentServerById(String id) {
        return findPersistentServerById(id).thenApply(persistentServer -> persistentServer.orElseThrow(
                () -> ApiErrors.notFound("Persistent server with ID '" + id + "' not found")
        ));
    }

    @Override
    public CompletableFuture<Optional<PersistentServer>> findPersistentServerById(String id) {
        if (!Identifiers.isUuid(id)) {
            return CompletableFuture.completedFuture(Optional.empty());
        }
        return ExactLookups.findOne(
                cache,
                PersistentServerCacheKeys.byId(id),
                () -> controller.call(() -> persistentServerReader.findPersistentServerById(id))
        );
    }

    @Override
    public CompletableFuture<PersistentServer> getPersistentServerByName(String name) {
        return findPersistentServerByName(name).thenApply(persistentServer -> persistentServer.orElseThrow(
                () -> ApiErrors.notFound("Persistent server '" + name + "' not found")
        ));
    }

    @Override
    public CompletableFuture<Optional<PersistentServer>> findPersistentServerByName(String name) {
        return ExactLookups.findOne(
                cache,
                PersistentServerCacheKeys.byName(name),
                () -> controller.call(() -> persistentServerReader.findPersistentServerByName(name))
        );
    }

    @Override
    public CompletableFuture<List<PersistentServer>> getAllPersistentServers(@Nullable PersistentServerQuery query) {
        PersistentServerListRequest request = PersistentServerListRequest.capture(query);
        return cache.fetch(
                request.cacheKey(),
                () -> controller.call(() -> persistentServerReader.listPersistentServers(request))
        );
    }

    @Override
    public CompletableFuture<PersistentServer> createPersistentServer(CreatePersistentServerRequest request) {
        return controller.call(() -> createPersistentServerWithBlueprint(request));
    }

    private PersistentServer createPersistentServerWithBlueprint(
            CreatePersistentServerRequest request
    ) throws ApiException {
        WorkflowsConfig workflows = createRequestDefaults.defaultWorkflows(request.getWorkflows());
        CreateBlueprintRequest inlineBlueprint = createRequestDefaults.defaultInlineBlueprint(
                request.getCreateBlueprint(),
                workflows
        );

        // Reject invalid input while there is nothing to roll back.
        ModelsCreatePersistentServerRequest serverRequest = writeMapper.mapCreateRequest(request, workflows);
        inlineBlueprintSupport.validateInlineBlueprintSource(inlineBlueprint, request.getSource());

        String createdBlueprintId = inlineBlueprintSupport.createBlueprint(request.getName(), inlineBlueprint);
        SourceConfig source = createdBlueprintId != null
                ? inlineBlueprintSupport.buildInlineBlueprintSource(request.getSource(), createdBlueprintId)
                : request.getSource();
        if (source != null) {
            serverRequest.setSource(ConfigRequestMapper.mapSource(source));
        }

        ModelsCreatePersistentServerResponse response;
        try {
            response = persistentServersApi.createPersistentServer(networkId, serverRequest);
        } catch (ApiException e) {
            throw inlineBlueprintSupport.rollBackAfterCreateFailure(
                    "persistent server",
                    createdBlueprintId,
                    e,
                    () -> persistentServerExistsWithBlueprint(request.getName(), createdBlueprintId)
            );
        }

        invalidatePersistentServerLookups();
        return writeMapper.mapCreatedPersistentServer(response);
    }

    private boolean persistentServerExistsWithBlueprint(String name, String blueprintId) {
        try {
            return persistentServerReader.persistentServerExistsWithBlueprint(name, blueprintId);
        } catch (ApiException e) {
            throw ApiErrors.from(e);
        }
    }

    @Override
    public CompletableFuture<PersistentServer> updatePersistentServer(String id, UpdatePersistentServerRequest request) {
        // The patch and the read back share one stage, so cancelling it before it starts prevents both.
        return CompletableFuture.completedFuture(request)
                .thenComposeAsync(pending -> patchAndReadBack(id, pending), executor);
    }

    private CompletableFuture<PersistentServer> patchAndReadBack(String id, UpdatePersistentServerRequest request) {
        try {
            ModelsPatchPersistentServerRequest patch = writeMapper.mapPatchRequest(request);
            persistentServersApi.patchPersistentServer(networkId, id, patch);
            invalidatePersistentServer(id);
        } catch (ApiException e) {
            throw ApiErrors.from(e);
        }

        // If this fails the caller gets the error, but the patch stays applied.
        return getPersistentServerById(id);
    }

    @Override
    public CompletableFuture<Void> deletePersistentServer(String id) {
        return controller.run(() -> {
            String blueprintId = inlineBlueprintSupport.getReferencedBlueprintId(
                    persistentServerReader.findPersistentServerSource(id)
            );
            persistentServersApi.deletePersistentServer(networkId, id);
            invalidatePersistentServer(id);

            // If this fails the caller gets the error, but the persistent server stays deleted.
            inlineBlueprintSupport.deleteBlueprint(blueprintId);
        });
    }

    @Override
    public CompletableFuture<Map<String, Object>> updatePersistentServerProperties(String id, Map<String, Object> properties) {
        return controller.call(() -> {
            ModelsPatchPropertiesRequest request = new ModelsPatchPropertiesRequest().properties(properties);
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
        return controller.call(() -> {
            ModelsDeletePropertiesRequest request = new ModelsDeletePropertiesRequest().keys(keys);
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
        cache.invalidate(PersistentServerCacheKeys.byId(id));
        invalidatePersistentServerLookups();
    }

    private void invalidatePersistentServerLookups() {
        PersistentServerCacheKeys.LOOKUPS.forEach(cache::invalidateAll);
    }

    private static PersistentServersApi createPersistentServersApi(CloudApiOptions options, ApiClient httpClient) {
        PersistentServersApi api = new PersistentServersApi(httpClient);
        api.setCustomBaseUrl(options.getControllerUrl());
        return api;
    }

    private static BlueprintsApi createBlueprintsApi(CloudApiOptions options, ApiClient httpClient) {
        BlueprintsApi api = new BlueprintsApi(httpClient);
        api.setCustomBaseUrl(options.getControllerUrl());
        return api;
    }
}
