package app.simplecloud.api.internal.group;

import app.simplecloud.api.CloudApiOptions;
import app.simplecloud.api.blueprint.CreateBlueprintRequest;
import app.simplecloud.api.cache.QueryCache;
import app.simplecloud.api.group.CreateGroupRequest;
import app.simplecloud.api.group.Group;
import app.simplecloud.api.group.GroupApi;
import app.simplecloud.api.group.GroupQuery;
import app.simplecloud.api.group.GroupStartQueue;
import app.simplecloud.api.group.UpdateGroupRequest;
import app.simplecloud.api.group.WorkflowsConfig;
import app.simplecloud.api.internal.ValueOrFailure;
import app.simplecloud.api.internal.blueprint.InlineBlueprintLifecycle;
import app.simplecloud.api.internal.cache.ExactLookups;
import app.simplecloud.api.internal.cache.GroupCacheKeys;
import app.simplecloud.api.internal.config.RequestConfigMapper;
import app.simplecloud.api.internal.create.CreateRequestDefaults;
import app.simplecloud.api.internal.web.ApiErrors;
import app.simplecloud.api.internal.web.ControllerRequestRunner;
import app.simplecloud.api.internal.web.Identifiers;
import app.simplecloud.api.internal.web.SubmittedCollections;
import app.simplecloud.api.web.ApiClient;
import app.simplecloud.api.web.ApiException;
import app.simplecloud.api.web.apis.BlueprintsApi;
import app.simplecloud.api.web.apis.ServerGroupsApi;
import app.simplecloud.api.web.models.ModelsCreateServerGroupRequest;
import app.simplecloud.api.web.models.ModelsCreateServerGroupResponse;
import app.simplecloud.api.web.models.ModelsDeletePropertiesRequest;
import app.simplecloud.api.web.models.ModelsDeletePropertiesResponse;
import app.simplecloud.api.web.models.ModelsListServerGroupStartQueueResponse;
import app.simplecloud.api.web.models.ModelsPatchPropertiesRequest;
import app.simplecloud.api.web.models.ModelsPatchPropertiesResponse;
import app.simplecloud.api.web.models.ModelsPatchServerGroupRequest;
import app.simplecloud.api.web.models.ModelsQueueServerGroupStartRequest;
import app.simplecloud.api.web.models.ModelsSourceConfig;
import app.simplecloud.api.web.models.ModelsUpdateServerGroupResponse;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;

public class GroupApiImpl implements GroupApi {

    private final String networkId;
    private final ServerGroupsApi serverGroupsApi;
    private final GroupReader groupReader;
    private final GroupWriteMapper writeMapper;
    private final InlineBlueprintLifecycle inlineBlueprintLifecycle;
    private final CreateRequestDefaults createRequestDefaults = new CreateRequestDefaults();
    private final QueryCache cache;
    private final ControllerRequestRunner requestRunner;

    public GroupApiImpl(CloudApiOptions options, QueryCache cache, ApiClient httpClient, Executor executor) {
        this(
                options,
                cache,
                new ServerGroupsApi(httpClient),
                new InlineBlueprintLifecycle(options, new BlueprintsApi(httpClient)),
                executor
        );
    }

    GroupApiImpl(CloudApiOptions options,
                 QueryCache cache,
                 ServerGroupsApi serverGroupsApi,
                 InlineBlueprintLifecycle inlineBlueprintLifecycle,
                 Executor executor) {
        this.networkId = options.getNetworkId();
        this.serverGroupsApi = serverGroupsApi;
        this.groupReader = new GroupReader(serverGroupsApi, networkId);
        this.writeMapper = new GroupWriteMapper(createRequestDefaults);
        this.inlineBlueprintLifecycle = inlineBlueprintLifecycle;
        this.cache = cache;
        this.requestRunner = new ControllerRequestRunner(executor);
    }

    @Override
    public CompletableFuture<Group> getGroupById(String id) {
        return findGroupById(id).thenApply(group -> group.orElseThrow(
                () -> ApiErrors.notFound("Group with ID '" + id + "' not found")
        ));
    }

    @Override
    public CompletableFuture<Optional<Group>> findGroupById(String id) {
        if (!Identifiers.isUuid(id)) {
            return CompletableFuture.completedFuture(Optional.empty());
        }
        return ExactLookups.findOne(
                cache,
                GroupCacheKeys.byId(id),
                () -> requestRunner.call(() -> groupReader.findGroupById(id))
        );
    }

    @Override
    public CompletableFuture<Group> getGroupByName(String name) {
        return findGroupByName(name).thenApply(group -> group.orElseThrow(
                () -> ApiErrors.notFound("Group '" + name + "' not found")
        ));
    }

    @Override
    public CompletableFuture<Optional<Group>> findGroupByName(String name) {
        return ExactLookups.findOne(
                cache,
                GroupCacheKeys.byName(name),
                () -> requestRunner.call(() -> groupReader.findGroupByName(name))
        );
    }

    @Override
    public CompletableFuture<List<Group>> getAllGroups(@Nullable GroupQuery query) {
        GroupListRequest request = GroupListRequest.capture(query);
        return cache.fetch(
                request.cacheKey(),
                () -> requestRunner.call(() -> groupReader.listGroups(request))
        );
    }

    @Override
    public CompletableFuture<Group> createGroup(CreateGroupRequest request) {
        return requestRunner.call(() -> validateAndCreateGroup(request));
    }

    private Group validateAndCreateGroup(CreateGroupRequest request) throws ApiException {
        WorkflowsConfig workflows = createRequestDefaults.defaultWorkflows(request.getWorkflows());
        CreateBlueprintRequest inlineBlueprint = createRequestDefaults.defaultInlineBlueprint(
                request.getCreateBlueprint(),
                workflows
        );

        // Reject invalid input while there is nothing to roll back.
        ModelsCreateServerGroupRequest groupRequest = writeMapper.mapCreateRequest(request, workflows);
        inlineBlueprintLifecycle.validateInlineBlueprintSource(inlineBlueprint, request.getSource());

        ModelsCreateServerGroupResponse response;
        if (inlineBlueprint == null) {
            response = serverGroupsApi.createServerGroup(networkId, groupRequest);
        } else {
            response = createGroupWithInlineBlueprint(groupRequest, inlineBlueprint);
        }

        invalidateGroupLookups();
        return writeMapper.mapCreatedGroup(response);
    }

    private ModelsCreateServerGroupResponse createGroupWithInlineBlueprint(
            ModelsCreateServerGroupRequest groupRequest,
            CreateBlueprintRequest inlineBlueprint
    ) throws ApiException {
        String name = groupRequest.getName();
        String blueprintId = inlineBlueprintLifecycle.createBlueprint(name, inlineBlueprint);
        groupRequest.setSource(RequestConfigMapper.mapBlueprintSource(blueprintId));

        try {
            return serverGroupsApi.createServerGroup(networkId, groupRequest);
        } catch (ApiException createFailure) {
            boolean confirmedNotCreated = inlineBlueprintLifecycle.confirmNotCreated(
                    createFailure,
                    () -> groupReader.groupExistsWithBlueprint(name, blueprintId)
            );
            if (confirmedNotCreated) {
                // If this also fails, the caller gets the rollback error with createFailure as its cause.
                inlineBlueprintLifecycle.rollBackBlueprint("group", blueprintId, createFailure);
            }
            throw createFailure;
        }
    }

    @Override
    public CompletableFuture<Group> updateGroup(String id, UpdateGroupRequest request) {
        return requestRunner.call(() -> {
            ModelsPatchServerGroupRequest patch = writeMapper.mapPatchRequest(request);
            ModelsUpdateServerGroupResponse response = serverGroupsApi.patchServerGroup(networkId, id, patch);
            Group group = writeMapper.mapUpdatedGroup(response);

            invalidateEditedGroup(id);
            cache.set(GroupCacheKeys.byId(id), group);
            return group;
        });
    }

    @Override
    public CompletableFuture<Void> deleteGroup(String id) {
        return requestRunner.run(() -> {
            ModelsSourceConfig source = groupReader.findGroupSource(id);
            String blueprintId = inlineBlueprintLifecycle.getReferencedBlueprintId(source);

            serverGroupsApi.deleteServerGroup(networkId, id);
            cache.invalidate(GroupCacheKeys.byId(id));
            invalidateGroupLookups();

            if (blueprintId != null) {
                // If this fails the caller gets the error, but the group stays deleted.
                inlineBlueprintLifecycle.deleteBlueprintIfUnused(blueprintId);
            }
        });
    }

    @Override
    public CompletableFuture<Map<String, Object>> updateGroupProperties(String id, Map<String, Object> properties) {
        ValueOrFailure<Map<String, Object>> submittedProperties = SubmittedCollections.copyMap(properties);
        return requestRunner.call(() -> {
            ModelsPatchPropertiesRequest request = new ModelsPatchPropertiesRequest().properties(submittedProperties.getOrThrow());
            ModelsPatchPropertiesResponse response = serverGroupsApi.patchServerGroupProperties(networkId, id, request);
            invalidateEditedGroup(id);
            return Objects.requireNonNullElseGet(response.getProperties(), HashMap::new);
        });
    }

    @Override
    public CompletableFuture<Map<String, Object>> deleteGroupProperties(String id, List<String> keys) {
        ValueOrFailure<List<String>> submittedKeys = SubmittedCollections.copyList(keys);
        return requestRunner.call(() -> {
            ModelsDeletePropertiesRequest request = new ModelsDeletePropertiesRequest().keys(submittedKeys.getOrThrow());
            ModelsDeletePropertiesResponse response = serverGroupsApi.deleteServerGroupProperties(networkId, id, request);
            invalidateEditedGroup(id);
            return Objects.requireNonNullElseGet(response.getProperties(), HashMap::new);
        });
    }

    @Override
    public CompletableFuture<GroupStartQueue> getServerStartQueue() {
        return requestRunner.call(() -> {
            ModelsListServerGroupStartQueueResponse response = serverGroupsApi.listServerGroupStartQueue(networkId);
            return GroupStartQueueMapper.mapStartQueue(response);
        });
    }

    @Override
    public CompletableFuture<Void> requestServerStart(String serverGroupId) {
        return requestRunner.run(() -> {
            requireServerGroupId(serverGroupId);
            serverGroupsApi.queueServerGroupStart(
                    networkId,
                    new ModelsQueueServerGroupStartRequest().serverGroupId(serverGroupId)
            );
        });
    }

    @Override
    public CompletableFuture<Void> clearServerStartQueue(String serverGroupId) {
        return requestRunner.run(() -> {
            requireServerGroupId(serverGroupId);
            serverGroupsApi.clearServerGroupStartQueue(networkId, serverGroupId);
        });
    }

    private static void requireServerGroupId(String serverGroupId) {
        if (serverGroupId == null || serverGroupId.isBlank()) {
            throw new IllegalArgumentException("serverGroupId must not be blank");
        }
    }

    private void invalidateEditedGroup(String id) {
        cache.invalidate(GroupCacheKeys.byId(id));
        GroupCacheKeys.OUTDATED_BY_EDIT.forEach(cache::invalidateAll);
    }

    private void invalidateGroupLookups() {
        GroupCacheKeys.LOOKUPS.forEach(cache::invalidateAll);
    }
}
