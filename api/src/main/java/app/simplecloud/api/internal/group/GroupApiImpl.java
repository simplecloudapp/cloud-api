package app.simplecloud.api.internal.group;

import app.simplecloud.api.CloudApiException;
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
import app.simplecloud.api.internal.blueprint.BlueprintWriter;
import app.simplecloud.api.internal.cache.GroupCacheKeys;
import app.simplecloud.api.internal.config.RequestConfigMapper;
import app.simplecloud.api.internal.config.RequestDefaults;
import app.simplecloud.api.internal.networkcopy.NetworkCopy;
import app.simplecloud.api.internal.web.ApiErrors;
import app.simplecloud.api.internal.web.ControllerRequestRunner;
import app.simplecloud.api.internal.web.FilterChecks;
import app.simplecloud.api.internal.web.Identifiers;
import app.simplecloud.api.internal.web.CollectionCopies;
import app.simplecloud.api.web.ApiClient;
import app.simplecloud.api.web.ApiException;
import app.simplecloud.api.web.ApiResponse;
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
import app.simplecloud.api.web.models.ModelsUpdateServerGroupResponse;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;

public class GroupApiImpl implements GroupApi {

    private final String networkId;
    private final ServerGroupsApi serverGroupsApi;
    private final HttpGroupReader httpGroupReader;
    private final GroupReader cachedGroupReader;
    private final BlueprintWriter blueprintWriter;
    private final QueryCache cache;
    private final NetworkCopy networkCopy;
    private final ControllerRequestRunner requestRunner;

    public GroupApiImpl(CloudApiOptions options,
                        QueryCache cache,
                        NetworkCopy networkCopy,
                        ApiClient apiClient,
                        BlueprintWriter blueprintWriter,
                        Executor executor) {
        this(
                options,
                cache,
                networkCopy,
                new ServerGroupsApi(apiClient),
                blueprintWriter,
                executor
        );
    }

    GroupApiImpl(CloudApiOptions options,
                 QueryCache cache,
                 NetworkCopy networkCopy,
                 ServerGroupsApi serverGroupsApi,
                 BlueprintWriter blueprintWriter,
                 Executor executor) {
        this.networkId = options.getNetworkId();
        this.serverGroupsApi = serverGroupsApi;
        this.blueprintWriter = blueprintWriter;
        this.cache = cache;
        this.networkCopy = networkCopy;
        this.requestRunner = new ControllerRequestRunner(executor);
        this.httpGroupReader = new HttpGroupReader(serverGroupsApi, networkId);
        this.cachedGroupReader = new CachedGroupReader(cache, httpGroupReader, requestRunner);
    }

    @Override
    public CompletableFuture<Group> getGroupById(String id) {
        return findGroupById(id).thenApply(group -> group.orElseThrow(
                () -> ApiErrors.createNotFound("Group with ID '" + id + "' not found")
        ));
    }

    @Override
    public CompletableFuture<Optional<Group>> findGroupById(String id) {
        if (!Identifiers.isUuid(id)) {
            return CompletableFuture.completedFuture(Optional.empty());
        }
        return selectReader().thenCompose(reader -> reader.findGroupById(id));
    }

    @Override
    public CompletableFuture<Group> getGroupByName(String name) {
        return findGroupByName(name).thenApply(group -> group.orElseThrow(
                () -> ApiErrors.createNotFound("Group '" + name + "' not found")
        ));
    }

    @Override
    public CompletableFuture<Optional<Group>> findGroupByName(String name) {
        try {
            FilterChecks.checkName("group name", name);
        } catch (CloudApiException invalidName) {
            return CompletableFuture.failedFuture(invalidName);
        }
        return selectReader().thenCompose(reader -> reader.findGroupByName(name));
    }

    @Override
    public CompletableFuture<List<Group>> getAllGroups(@Nullable GroupQuery query) {
        GroupListRequest request;
        try {
            request = GroupListRequest.capture(query);
        } catch (CloudApiException invalidFilter) {
            return CompletableFuture.failedFuture(invalidFilter);
        }
        return listGroups(request);
    }

    private CompletableFuture<List<Group>> listGroups(GroupListRequest request) {
        return selectReader().thenCompose(reader -> reader.listGroups(request));
    }

    @Override
    public CompletableFuture<Group> createGroup(CreateGroupRequest request) {
        return requestRunner.call(() -> validateAndCreateGroup(request));
    }

    private Group validateAndCreateGroup(CreateGroupRequest request) throws ApiException {
        WorkflowsConfig workflows = RequestDefaults.applyWorkflowDefaults(request.getWorkflows());
        CreateBlueprintRequest inlineBlueprint = RequestDefaults.applyInlineBlueprintDefaults(
                request.getCreateBlueprint(),
                workflows
        );

        // Reject invalid input while there is nothing to roll back.
        ModelsCreateServerGroupRequest groupRequest = GroupHttpMapper.mapCreateRequest(request, workflows);
        RequestConfigMapper.validateInlineBlueprintSource(inlineBlueprint, request.getSource());

        ApiResponse<ModelsCreateServerGroupResponse> response;
        if (inlineBlueprint == null) {
            response = serverGroupsApi.createServerGroupWithHttpInfo(networkId, groupRequest);
        } else {
            response = createGroupWithBlueprint(groupRequest, inlineBlueprint);
        }

        ModelsCreateServerGroupResponse createdGroup = response.getData();
        makeWriteVisible(createdGroup.getServerGroupId(), response);
        return GroupHttpMapper.mapCreatedGroup(createdGroup);
    }

    private ApiResponse<ModelsCreateServerGroupResponse> createGroupWithBlueprint(
            ModelsCreateServerGroupRequest groupRequest,
            CreateBlueprintRequest inlineBlueprint
    ) throws ApiException {
        String blueprintId = blueprintWriter.createBlueprint(groupRequest.getName(), inlineBlueprint);
        groupRequest.setSource(RequestConfigMapper.mapBlueprintSource(blueprintId));
        try {
            return serverGroupsApi.createServerGroupWithHttpInfo(networkId, groupRequest);
        } catch (ApiException createFailure) {
            blueprintWriter.deleteAfterFailedCreation(blueprintId, "group", createFailure);
            throw createFailure;
        }
    }

    @Override
    public CompletableFuture<Group> updateGroup(String id, UpdateGroupRequest request) {
        return requestRunner.call(() -> {
            ModelsPatchServerGroupRequest patch = GroupHttpMapper.mapPatchRequest(request);
            ApiResponse<ModelsUpdateServerGroupResponse> response =
                    serverGroupsApi.patchServerGroupWithHttpInfo(networkId, id, patch);

            makeWriteVisible(id, response);
            Group group = GroupHttpMapper.mapUpdatedGroup(response.getData());
            cache.set(GroupCacheKeys.createIdKey(id), group);
            return group;
        });
    }

    @Override
    public CompletableFuture<Void> deleteGroup(String id) {
        return requestRunner.run(() -> {
            String blueprintId = httpGroupReader.findGroupBlueprintId(id);

            ApiResponse<?> response = serverGroupsApi.deleteServerGroupWithHttpInfo(networkId, id);
            makeWriteVisible(id, response);

            if (blueprintId != null) {
                // If this fails the caller gets the error, but the group stays deleted.
                blueprintWriter.deleteIfUnused(blueprintId);
            }
        });
    }

    @Override
    public CompletableFuture<Map<String, Object>> updateGroupProperties(String id, Map<String, Object> properties) {
        Map<String, Object> submittedProperties = CollectionCopies.copyMap(properties);
        return requestRunner.call(() -> {
            ModelsPatchPropertiesRequest request = new ModelsPatchPropertiesRequest().properties(submittedProperties);
            ApiResponse<ModelsPatchPropertiesResponse> response =
                    serverGroupsApi.patchServerGroupPropertiesWithHttpInfo(networkId, id, request);
            makeWriteVisible(id, response);
            return CollectionCopies.copyMapOrEmpty(response.getData().getProperties());
        });
    }

    @Override
    public CompletableFuture<Map<String, Object>> deleteGroupProperties(String id, List<String> keys) {
        List<String> submittedKeys = CollectionCopies.copyList(keys);
        return requestRunner.call(() -> {
            ModelsDeletePropertiesRequest request = new ModelsDeletePropertiesRequest().keys(submittedKeys);
            ApiResponse<ModelsDeletePropertiesResponse> response =
                    serverGroupsApi.deleteServerGroupPropertiesWithHttpInfo(networkId, id, request);
            makeWriteVisible(id, response);
            return CollectionCopies.copyMapOrEmpty(response.getData().getProperties());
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

    private void makeWriteVisible(String id, ApiResponse<?> response) {
        networkCopy.catchUpWithWrite(response);
        cache.invalidate(GroupCacheKeys.createIdKey(id));
        GroupCacheKeys.OUTDATED_BY_CHANGE.forEach(cache::invalidateAll);
    }

    private CompletableFuture<GroupReader> selectReader() {
        return networkCopy.findContentsAfterStart()
                .thenApply(contents -> contents != null ? new NetworkCopyGroupReader(contents) : cachedGroupReader);
    }
}
