package app.simplecloud.api.internal.persistentserver;

import app.simplecloud.api.CloudApiException;
import app.simplecloud.api.CloudApiOptions;
import app.simplecloud.api.blueprint.CreateBlueprintRequest;
import app.simplecloud.api.cache.QueryCache;
import app.simplecloud.api.cache.QueryKey;
import app.simplecloud.api.group.GroupServerType;
import app.simplecloud.api.group.SourceConfig;
import app.simplecloud.api.group.WorkflowsConfig;
import app.simplecloud.api.internal.blueprint.InlineBlueprintSupport;
import app.simplecloud.api.internal.create.CreateRequestDefaults;
import app.simplecloud.api.internal.networkcopy.NetworkCopy;
import app.simplecloud.api.internal.networkcopy.ReadMode;
import app.simplecloud.api.internal.networkcopy.RevisionHeaders;
import app.simplecloud.api.internal.networkcopy.StateRevision;
import app.simplecloud.api.internal.query.PersistentServerFilters;
import app.simplecloud.api.internal.query.PersistentServerReadApi;
import app.simplecloud.api.internal.query.QueryChecks;
import app.simplecloud.api.internal.values.ReadOnlyValues;
import app.simplecloud.api.internal.web.ApiErrors;
import app.simplecloud.api.internal.web.HttpPersistentServerMapper;
import app.simplecloud.api.internal.web.Identifiers;
import app.simplecloud.api.persistentserver.*;
import app.simplecloud.api.web.ApiException;
import app.simplecloud.api.web.ApiClient;
import app.simplecloud.api.web.ApiResponse;
import app.simplecloud.api.web.apis.BlueprintsApi;
import app.simplecloud.api.web.apis.PersistentServersApi;
import app.simplecloud.api.web.models.*;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;

public class PersistentServerApiImpl implements PersistentServerApi {
    private final CloudApiOptions options;
    private final PersistentServersApi persistentServersApi;
    private final InlineBlueprintSupport inlineBlueprintSupport;
    private final CreateRequestDefaults createRequestDefaults;
    private final QueryCache cache;
    private final Executor executor;
    private final NetworkCopy networkCopy;
    private final HttpPersistentServerReadApi httpReadApi;

    public PersistentServerApiImpl(CloudApiOptions options,
                                   QueryCache cache,
                                   ApiClient httpClient,
                                   Executor executor,
                                   NetworkCopy networkCopy) {
        this(
                options,
                cache,
                createPersistentServersApi(options, httpClient),
                new InlineBlueprintSupport(options, createBlueprintsApi(options, httpClient)),
                executor,
                networkCopy
        );
    }

    PersistentServerApiImpl(CloudApiOptions options,
                            QueryCache cache,
                            PersistentServersApi persistentServersApi,
                            InlineBlueprintSupport inlineBlueprintSupport,
                            Executor executor,
                            NetworkCopy networkCopy) {
        this.options = options;
        this.cache = cache;
        this.persistentServersApi = persistentServersApi;
        this.inlineBlueprintSupport = inlineBlueprintSupport;
        this.createRequestDefaults = new CreateRequestDefaults();
        this.executor = executor;
        this.networkCopy = networkCopy;
        this.httpReadApi = new HttpPersistentServerReadApi(options, persistentServersApi, cache, executor);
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
        return awaitPersistentServerReader().thenCompose(reader -> reader.findPersistentServerById(id));
    }

    @Override
    public CompletableFuture<PersistentServer> getPersistentServerByName(String name) {
        return findPersistentServerByName(name).thenApply(persistentServer -> persistentServer.orElseThrow(
                () -> ApiErrors.notFound("Persistent server '" + name + "' not found")
        ));
    }

    @Override
    public CompletableFuture<Optional<PersistentServer>> findPersistentServerByName(String name) {
        try {
            QueryChecks.checkPersistentServerName(name);
        } catch (CloudApiException refusal) {
            return CompletableFuture.failedFuture(refusal);
        }
        return awaitPersistentServerReader().thenCompose(reader -> reader.findPersistentServerByName(name));
    }

    @Override
    public CompletableFuture<List<PersistentServer>> getAllPersistentServers(@Nullable PersistentServerQuery query) {
        try {
            QueryChecks.checkPersistentServerQuery(query);
        } catch (CloudApiException refusal) {
            return CompletableFuture.failedFuture(refusal);
        }
        PersistentServerFilters filters = query == null ? null : PersistentServerFilters.copyOf(query);
        return awaitPersistentServerReader().thenCompose(reader -> reader.listPersistentServers(filters));
    }

    private CompletableFuture<PersistentServerReadApi> awaitPersistentServerReader() {
        return networkCopy.awaitReadMode().thenApply(this::selectPersistentServerReadApi);
    }

    private PersistentServerReadApi selectPersistentServerReadApi(ReadMode mode) {
        return switch (mode) {
            case HTTP -> httpReadApi;
            case LOCAL -> networkCopy;
        };
    }

    private boolean persistentServerExistsWithBlueprint(String name, @Nullable String blueprintId) {
        if (blueprintId == null) {
            return false;
        }

        try {
            List<ModelsPersistentServerSummary> servers = httpReadApi.fetchPersistentServerSummariesByName(name);
            return servers.stream().anyMatch(summary -> sourceReferencesBlueprint(summary.getSource(), blueprintId));
        } catch (ApiException e) {
            throw ApiErrors.from(e);
        }
    }

    @Override
    public CompletableFuture<PersistentServer> createPersistentServer(CreatePersistentServerRequest request) {
        return CompletableFuture.supplyAsync(() -> {
            try {
                var response = requestPersistentServerCreation(request);
                StateRevision revision = RevisionHeaders.read(response);
                networkCopy.awaitWriteRevision(revision);

                var data = response.getData();
                invalidatePersistentServerLists();
                return HttpPersistentServerMapper.fromCreateResponse(data);
            } catch (ApiException e) {
                throw ApiErrors.from(e);
            }
        }, executor);
    }

    private ApiResponse<ModelsCreatePersistentServerResponse> requestPersistentServerCreation(
            CreatePersistentServerRequest request
    ) throws ApiException {
        WorkflowsConfig workflows = createRequestDefaults.defaultWorkflows(request.getWorkflows());
        CreateBlueprintRequest blueprint = createRequestDefaults.defaultInlineBlueprint(
                request.getCreateBlueprint(),
                workflows
        );
        ModelsCreatePersistentServerRequest apiRequest = buildCreatePersistentServerRequest(request, workflows, blueprint);

        String blueprintId = inlineBlueprintSupport.createBlueprint(request.getName(), blueprint);
        SourceConfig source = blueprintId != null
                ? inlineBlueprintSupport.buildInlineBlueprintSource(request.getSource(), blueprintId)
                : request.getSource();
        if (source != null) {
            apiRequest.setSource(convertSourceConfig(source));
        }

        try {
            return persistentServersApi.createPersistentServerWithHttpInfo(options.getNetworkId(), apiRequest);
        } catch (ApiException e) {
            throw inlineBlueprintSupport.rollBackAfterCreateFailure(
                    "persistent server",
                    blueprintId,
                    e,
                    () -> persistentServerExistsWithBlueprint(request.getName(), blueprintId)
            );
        }
    }

    private ModelsCreatePersistentServerRequest buildCreatePersistentServerRequest(
            CreatePersistentServerRequest request,
            WorkflowsConfig workflows,
            @Nullable CreateBlueprintRequest blueprint
    ) {
        GroupServerType effectiveType = createRequestDefaults.defaultType(request.getType());
        int effectiveMaxPlayers = createRequestDefaults.defaultMaxPlayers(request.getMaxPlayers());
        boolean effectiveActive = createRequestDefaults.defaultActive(request.getActive());
        Map<String, Object> effectiveProperties = createRequestDefaults.defaultProperties(request.getProperties());
        List<String> effectiveTags = createRequestDefaults.defaultTags(request.getName(), request.getTags());

        inlineBlueprintSupport.validateInlineBlueprintSource(blueprint, request.getSource());

        ModelsCreatePersistentServerRequest apiRequest = new ModelsCreatePersistentServerRequest();
        apiRequest.setName(request.getName());
        apiRequest.setMinMemory(request.getMinMemory());
        apiRequest.setMaxMemory(request.getMaxMemory());
        apiRequest.setMaxPlayers(effectiveMaxPlayers);
        apiRequest.setActive(effectiveActive);
        apiRequest.setPriority(request.getPriority());
        apiRequest.setServerhostId(request.getServerhostId());
        apiRequest.setProperties(effectiveProperties);
        apiRequest.setTags(effectiveTags);
        apiRequest.setType(ModelsCreatePersistentServerRequest.TypeEnum.valueOf(effectiveType.name()));
        apiRequest.setWorkflows(convertWorkflowsConfig(workflows));
        return apiRequest;
    }

    @Override
    public CompletableFuture<PersistentServer> updatePersistentServer(String id, UpdatePersistentServerRequest request) {
        return CompletableFuture.supplyAsync(() -> {
            try {
                var response = requestPersistentServerUpdate(id, request);
                StateRevision revision = RevisionHeaders.read(response);
                networkCopy.awaitWriteRevision(revision);

                var data = response.getData();
                invalidatePersistentServerCache(id);
                return HttpPersistentServerMapper.fromUpdateResponse(data);
            } catch (ApiException e) {
                throw ApiErrors.from(e);
            }
        }, executor);
    }

    private ApiResponse<ModelsUpdatePersistentServerResponse> requestPersistentServerUpdate(
            String id, UpdatePersistentServerRequest request
    ) throws ApiException {
        ModelsPatchPersistentServerRequest apiRequest = new ModelsPatchPersistentServerRequest();
        apiRequest.setName(request.getName());
        apiRequest.setMinMemory(request.getMinMemory());
        apiRequest.setMaxMemory(request.getMaxMemory());
        apiRequest.setMaxPlayers(request.getMaxPlayers());
        apiRequest.setActive(request.getActive());
        apiRequest.setPriority(request.getPriority());
        apiRequest.setServerhostId(request.getServerhostId());
        apiRequest.setProperties(request.getProperties());
        apiRequest.setTags(request.getTags());

        if (request.getType() != null) {
            apiRequest.setType(ModelsPatchPersistentServerRequest.TypeEnum.valueOf(request.getType().name()));
        }
        if (request.getSource() != null) {
            apiRequest.setSource(convertSourceConfig(request.getSource()));
        }
        if (request.getWorkflows() != null) {
            apiRequest.setWorkflows(convertWorkflowsConfig(request.getWorkflows()));
        }

        return persistentServersApi.patchPersistentServerWithHttpInfo(options.getNetworkId(), id, apiRequest);
    }

    @Override
    public CompletableFuture<Void> deletePersistentServer(String id) {
        return CompletableFuture.runAsync(() -> {
            try {
                String blueprintId = findAttachedBlueprintId(id);
                StateRevision revision = requestPersistentServerDeletion(id);
                networkCopy.awaitWriteRevision(revision);
                invalidatePersistentServerCache(id);
                inlineBlueprintSupport.deleteBlueprint(blueprintId);
            } catch (ApiException e) {
                throw ApiErrors.from(e);
            }
        }, executor);
    }

    private @Nullable StateRevision requestPersistentServerDeletion(String id) throws ApiException {
        var response = persistentServersApi.deletePersistentServerWithHttpInfo(options.getNetworkId(), id);
        return RevisionHeaders.read(response);
    }

    @Override
    public CompletableFuture<Map<String, Object>> updatePersistentServerProperties(String id, Map<String, Object> properties) {
        return CompletableFuture.supplyAsync(() -> {
            try {
                var response = requestPersistentServerPropertyUpdate(id, properties);
                StateRevision revision = RevisionHeaders.read(response);
                networkCopy.awaitWriteRevision(revision);

                var data = response.getData();
                invalidatePersistentServerCache(id);
                return ReadOnlyValues.copyMapOrEmpty(data.getProperties());
            } catch (ApiException e) {
                throw ApiErrors.from(e);
            }
        }, executor);
    }

    private ApiResponse<ModelsPatchPropertiesResponse> requestPersistentServerPropertyUpdate(
            String id, Map<String, Object> properties
    ) throws ApiException {
        ModelsPatchPropertiesRequest request = new ModelsPatchPropertiesRequest();
        request.setProperties(properties);
        return persistentServersApi.patchPersistentServerPropertiesWithHttpInfo(options.getNetworkId(), id, request);
    }

    @Override
    public CompletableFuture<Map<String, Object>> deletePersistentServerProperties(String id, List<String> keys) {
        return CompletableFuture.supplyAsync(() -> {
            try {
                var response = requestPersistentServerPropertyDeletion(id, keys);
                StateRevision revision = RevisionHeaders.read(response);
                networkCopy.awaitWriteRevision(revision);

                var data = response.getData();
                invalidatePersistentServerCache(id);
                return ReadOnlyValues.copyMapOrEmpty(data.getProperties());
            } catch (ApiException e) {
                throw ApiErrors.from(e);
            }
        }, executor);
    }

    private ApiResponse<ModelsDeletePropertiesResponse> requestPersistentServerPropertyDeletion(
            String id, List<String> keys
    ) throws ApiException {
        ModelsDeletePropertiesRequest request = new ModelsDeletePropertiesRequest();
        request.setKeys(keys);
        return persistentServersApi.deletePersistentServerPropertiesWithHttpInfo(options.getNetworkId(), id, request);
    }

    private void invalidatePersistentServerCache(String id) {
        cache.invalidate(QueryKey.of("persistentServer", id));
        invalidatePersistentServerLists();
    }

    private void invalidatePersistentServerLists() {
        cache.invalidateAll(QueryKey.of("persistentServers"));
        cache.invalidateAll(QueryKey.of("persistentServer", "name"));
    }

    private ModelsSourceConfig convertSourceConfig(SourceConfig config) {
        ModelsSourceConfig result = new ModelsSourceConfig();
        if (config.getType() != null) {
            result.setType(ModelsSourceConfig.TypeEnum.valueOf(config.getType().name()));
        }
        result.setBlueprint(config.getBlueprint());
        result.setImage(config.getImage());
        return result;
    }

    private boolean sourceReferencesBlueprint(@Nullable ModelsSourceConfig source, String blueprintId) {
        return source != null && blueprintId.equals(source.getBlueprint());
    }

    @Nullable
    private String findAttachedBlueprintId(String persistentServerId) throws ApiException {
        List<ModelsPersistentServerSummary> servers = httpReadApi.fetchPersistentServerSummariesById(persistentServerId);
        for (ModelsPersistentServerSummary summary : servers) {
            String blueprintId = inlineBlueprintSupport.getReferencedBlueprintId(summary.getSource());
            if (blueprintId != null) {
                return blueprintId;
            }
        }
        return null;
    }

    private ModelsWorkflowsConfig convertWorkflowsConfig(WorkflowsConfig config) {
        ModelsWorkflowsConfig result = new ModelsWorkflowsConfig();
        result.setManual(config.getManual());

        if (config.getWhen() != null) {
            ModelsWorkflowWhen when = new ModelsWorkflowWhen();
            when.setStart(config.getWhen().getStart());
            when.setStop(config.getWhen().getStop());
            result.setWhen(when);
        }

        return result;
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
