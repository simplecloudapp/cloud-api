package app.simplecloud.api.internal.persistentserver;

import app.simplecloud.api.CloudApiOptions;
import app.simplecloud.api.blueprint.CreateBlueprintRequest;
import app.simplecloud.api.cache.QueryCache;
import app.simplecloud.api.group.WorkflowsConfig;
import app.simplecloud.api.internal.ValueOrFailure;
import app.simplecloud.api.internal.blueprint.InlineBlueprintLifecycle;
import app.simplecloud.api.internal.cache.ExactLookups;
import app.simplecloud.api.internal.cache.PersistentServerCacheKeys;
import app.simplecloud.api.internal.config.RequestConfigMapper;
import app.simplecloud.api.internal.create.CreateRequestDefaults;
import app.simplecloud.api.internal.web.ApiErrors;
import app.simplecloud.api.internal.web.ControllerRequestRunner;
import app.simplecloud.api.internal.web.Identifiers;
import app.simplecloud.api.internal.web.SubmittedCollections;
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
import app.simplecloud.api.web.models.ModelsSourceConfig;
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
    private final PersistentServerReader persistentServerReader;
    private final PersistentServerWriteMapper writeMapper;
    private final InlineBlueprintLifecycle inlineBlueprintLifecycle;
    private final CreateRequestDefaults createRequestDefaults = new CreateRequestDefaults();
    private final QueryCache cache;
    private final ControllerRequestRunner requestRunner;

    public PersistentServerApiImpl(CloudApiOptions options, QueryCache cache, ApiClient httpClient, Executor executor) {
        this(
                options,
                cache,
                new PersistentServersApi(httpClient),
                new InlineBlueprintLifecycle(options, new BlueprintsApi(httpClient)),
                executor
        );
    }

    PersistentServerApiImpl(CloudApiOptions options,
                            QueryCache cache,
                            PersistentServersApi persistentServersApi,
                            InlineBlueprintLifecycle inlineBlueprintLifecycle,
                            Executor executor) {
        this.networkId = options.getNetworkId();
        this.persistentServersApi = persistentServersApi;
        this.persistentServerReader = new PersistentServerReader(persistentServersApi, networkId);
        this.writeMapper = new PersistentServerWriteMapper(createRequestDefaults);
        this.inlineBlueprintLifecycle = inlineBlueprintLifecycle;
        this.cache = cache;
        this.requestRunner = new ControllerRequestRunner(executor);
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
                () -> requestRunner.call(() -> persistentServerReader.findPersistentServerById(id))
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
                () -> requestRunner.call(() -> persistentServerReader.findPersistentServerByName(name))
        );
    }

    @Override
    public CompletableFuture<List<PersistentServer>> getAllPersistentServers(@Nullable PersistentServerQuery query) {
        PersistentServerListRequest request = PersistentServerListRequest.capture(query);
        return cache.fetch(
                request.cacheKey(),
                () -> requestRunner.call(() -> persistentServerReader.listPersistentServers(request))
        );
    }

    @Override
    public CompletableFuture<PersistentServer> createPersistentServer(CreatePersistentServerRequest request) {
        return requestRunner.call(() -> validateAndCreatePersistentServer(request));
    }

    private PersistentServer validateAndCreatePersistentServer(
            CreatePersistentServerRequest request
    ) throws ApiException {
        WorkflowsConfig workflows = createRequestDefaults.defaultWorkflows(request.getWorkflows());
        CreateBlueprintRequest inlineBlueprint = createRequestDefaults.defaultInlineBlueprint(
                request.getCreateBlueprint(),
                workflows
        );

        // Reject invalid input while there is nothing to roll back.
        ModelsCreatePersistentServerRequest serverRequest = writeMapper.mapCreateRequest(request, workflows);
        inlineBlueprintLifecycle.validateInlineBlueprintSource(inlineBlueprint, request.getSource());

        ModelsCreatePersistentServerResponse response;
        if (inlineBlueprint == null) {
            response = persistentServersApi.createPersistentServer(networkId, serverRequest);
        } else {
            response = createPersistentServerWithInlineBlueprint(serverRequest, inlineBlueprint);
        }

        invalidatePersistentServerLookups();
        return writeMapper.mapCreatedPersistentServer(response);
    }

    private ModelsCreatePersistentServerResponse createPersistentServerWithInlineBlueprint(
            ModelsCreatePersistentServerRequest serverRequest,
            CreateBlueprintRequest inlineBlueprint
    ) throws ApiException {
        String name = serverRequest.getName();
        String blueprintId = inlineBlueprintLifecycle.createBlueprint(name, inlineBlueprint);
        serverRequest.setSource(RequestConfigMapper.mapBlueprintSource(blueprintId));

        try {
            return persistentServersApi.createPersistentServer(networkId, serverRequest);
        } catch (ApiException createFailure) {
            boolean confirmedNotCreated = inlineBlueprintLifecycle.confirmNotCreated(
                    createFailure,
                    () -> persistentServerReader.persistentServerExistsWithBlueprint(name, blueprintId)
            );
            if (confirmedNotCreated) {
                // If this also fails, the caller gets the rollback error with createFailure as its cause.
                inlineBlueprintLifecycle.rollBackBlueprint("persistent server", blueprintId, createFailure);
            }
            throw createFailure;
        }
    }

    @Override
    public CompletableFuture<PersistentServer> updatePersistentServer(String id, UpdatePersistentServerRequest request) {
        return requestRunner.call(() -> {
            ModelsPatchPersistentServerRequest patch = writeMapper.mapPatchRequest(request);
            ModelsUpdatePersistentServerResponse response = persistentServersApi.patchPersistentServer(networkId, id, patch);
            PersistentServer persistentServer = writeMapper.mapUpdatedPersistentServer(response);

            invalidateEditedPersistentServer(id);
            cache.set(PersistentServerCacheKeys.byId(id), persistentServer);
            return persistentServer;
        });
    }

    @Override
    public CompletableFuture<Void> deletePersistentServer(String id) {
        return requestRunner.run(() -> {
            ModelsSourceConfig source = persistentServerReader.findPersistentServerSource(id);
            String blueprintId = inlineBlueprintLifecycle.getReferencedBlueprintId(source);

            persistentServersApi.deletePersistentServer(networkId, id);
            cache.invalidate(PersistentServerCacheKeys.byId(id));
            invalidatePersistentServerLookups();

            if (blueprintId != null) {
                // If this fails the caller gets the error, but the persistent server stays deleted.
                inlineBlueprintLifecycle.deleteBlueprintIfUnused(blueprintId);
            }
        });
    }

    @Override
    public CompletableFuture<Map<String, Object>> updatePersistentServerProperties(String id, Map<String, Object> properties) {
        ValueOrFailure<Map<String, Object>> submittedProperties = SubmittedCollections.copyMap(properties);
        return requestRunner.call(() -> {
            ModelsPatchPropertiesRequest request = new ModelsPatchPropertiesRequest().properties(submittedProperties.getOrThrow());
            ModelsPatchPropertiesResponse response = persistentServersApi.patchPersistentServerProperties(
                    networkId,
                    id,
                    request
            );
            invalidateEditedPersistentServer(id);
            return Objects.requireNonNullElseGet(response.getProperties(), HashMap::new);
        });
    }

    @Override
    public CompletableFuture<Map<String, Object>> deletePersistentServerProperties(String id, List<String> keys) {
        ValueOrFailure<List<String>> submittedKeys = SubmittedCollections.copyList(keys);
        return requestRunner.call(() -> {
            ModelsDeletePropertiesRequest request = new ModelsDeletePropertiesRequest().keys(submittedKeys.getOrThrow());
            ModelsDeletePropertiesResponse response = persistentServersApi.deletePersistentServerProperties(
                    networkId,
                    id,
                    request
            );
            invalidateEditedPersistentServer(id);
            return Objects.requireNonNullElseGet(response.getProperties(), HashMap::new);
        });
    }

    private void invalidateEditedPersistentServer(String id) {
        cache.invalidate(PersistentServerCacheKeys.byId(id));
        PersistentServerCacheKeys.OUTDATED_BY_EDIT.forEach(cache::invalidateAll);
    }

    private void invalidatePersistentServerLookups() {
        PersistentServerCacheKeys.LOOKUPS.forEach(cache::invalidateAll);
    }
}
