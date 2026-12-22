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
import app.simplecloud.api.internal.blueprint.BlueprintWriter;
import app.simplecloud.api.internal.cache.GroupCacheKeys;
import app.simplecloud.api.internal.config.RequestConfigMapper;
import app.simplecloud.api.internal.config.RequestDefaults;
import app.simplecloud.api.internal.web.ApiErrors;
import app.simplecloud.api.internal.web.ControllerRequestRunner;
import app.simplecloud.api.internal.web.Identifiers;
import app.simplecloud.api.internal.web.SubmittedCollections;
import app.simplecloud.api.web.ApiClient;
import app.simplecloud.api.web.ApiException;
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
    private final HttpGroupReader httpGroupReader;
    private final CachedGroupReader cachedGroupReader;
    private final GroupHttpMapper groupHttpMapper;
    private final BlueprintWriter blueprintWriter;
    private final RequestDefaults requestDefaults = new RequestDefaults();
    private final QueryCache cache;
    private final ControllerRequestRunner requestRunner;

    public GroupApiImpl(CloudApiOptions options,
                        QueryCache cache,
                        ApiClient apiClient,
                        BlueprintWriter blueprintWriter,
                        Executor executor) {
        this(
                options,
                cache,
                new ServerGroupsApi(apiClient),
                blueprintWriter,
                executor
        );
    }

    GroupApiImpl(CloudApiOptions options,
                 QueryCache cache,
                 ServerGroupsApi serverGroupsApi,
                 BlueprintWriter blueprintWriter,
                 Executor executor) {
        this.networkId = options.getNetworkId();
        this.serverGroupsApi = serverGroupsApi;
        this.groupHttpMapper = new GroupHttpMapper(requestDefaults);
        this.blueprintWriter = blueprintWriter;
        this.cache = cache;
        this.requestRunner = new ControllerRequestRunner(executor);
        this.httpGroupReader = new HttpGroupReader(serverGroupsApi, networkId);
        this.cachedGroupReader = new CachedGroupReader(cache, httpGroupReader, requestRunner);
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
        return cachedGroupReader.findGroupById(id);
    }

    @Override
    public CompletableFuture<Group> getGroupByName(String name) {
        return findGroupByName(name).thenApply(group -> group.orElseThrow(
                () -> ApiErrors.notFound("Group '" + name + "' not found")
        ));
    }

    @Override
    public CompletableFuture<Optional<Group>> findGroupByName(String name) {
        return cachedGroupReader.findGroupByName(name);
    }

    @Override
    public CompletableFuture<List<Group>> getAllGroups(@Nullable GroupQuery query) {
        GroupListRequest request = GroupListRequest.capture(query);
        return cachedGroupReader.listGroups(request);
    }

    @Override
    public CompletableFuture<Group> createGroup(CreateGroupRequest request) {
        return requestRunner.call(() -> validateAndCreateGroup(request));
    }

    private Group validateAndCreateGroup(CreateGroupRequest request) throws ApiException {
        WorkflowsConfig workflows = requestDefaults.applyWorkflowDefaults(request.getWorkflows());
        CreateBlueprintRequest inlineBlueprint = requestDefaults.applyInlineBlueprintDefaults(
                request.getCreateBlueprint(),
                workflows
        );

        // Reject invalid input while there is nothing to roll back.
        ModelsCreateServerGroupRequest groupRequest = groupHttpMapper.mapCreateRequest(request, workflows);
        BlueprintWriter.validateInlineBlueprintSource(inlineBlueprint, request.getSource());

        ModelsCreateServerGroupResponse response;
        if (inlineBlueprint == null) {
            response = serverGroupsApi.createServerGroup(networkId, groupRequest);
        } else {
            response = createGroupWithBlueprint(groupRequest, inlineBlueprint);
        }

        invalidateGroupListAndNameEntries();
        return groupHttpMapper.mapCreatedGroup(response);
    }

    private ModelsCreateServerGroupResponse createGroupWithBlueprint(
            ModelsCreateServerGroupRequest groupRequest,
            CreateBlueprintRequest inlineBlueprint
    ) throws ApiException {
        String blueprintId = blueprintWriter.createBlueprint(groupRequest.getName(), inlineBlueprint);
        groupRequest.setSource(RequestConfigMapper.mapBlueprintSource(blueprintId));
        try {
            return serverGroupsApi.createServerGroup(networkId, groupRequest);
        } catch (ApiException createFailure) {
            blueprintWriter.deleteAfterFailedCreation(blueprintId, "group", createFailure);
            throw createFailure;
        }
    }

    @Override
    public CompletableFuture<Group> updateGroup(String id, UpdateGroupRequest request) {
        return requestRunner.call(() -> {
            ModelsPatchServerGroupRequest patch = groupHttpMapper.mapPatchRequest(request);
            ModelsUpdateServerGroupResponse response = serverGroupsApi.patchServerGroup(networkId, id, patch);
            Group group = groupHttpMapper.mapUpdatedGroup(response);

            invalidateEditedGroup(id);
            cache.set(GroupCacheKeys.byId(id), group);
            return group;
        });
    }

    @Override
    public CompletableFuture<Void> deleteGroup(String id) {
        return requestRunner.run(() -> {
            String blueprintId = httpGroupReader.findGroupBlueprintId(id);

            serverGroupsApi.deleteServerGroup(networkId, id);
            cache.invalidate(GroupCacheKeys.byId(id));
            invalidateGroupListAndNameEntries();

            if (blueprintId != null) {
                // If this fails the caller gets the error, but the group stays deleted.
                blueprintWriter.deleteIfUnused(blueprintId);
            }
        });
    }

    @Override
    public CompletableFuture<Map<String, Object>> updateGroupProperties(String id, Map<String, Object> properties) {
        Map<String, Object> submittedProperties = SubmittedCollections.copyMap(properties);
        return requestRunner.call(() -> {
            ModelsPatchPropertiesRequest request = new ModelsPatchPropertiesRequest().properties(submittedProperties);
            ModelsPatchPropertiesResponse response = serverGroupsApi.patchServerGroupProperties(networkId, id, request);
            invalidateEditedGroup(id);
            return Objects.requireNonNullElseGet(response.getProperties(), HashMap::new);
        });
    }

    @Override
    public CompletableFuture<Map<String, Object>> deleteGroupProperties(String id, List<String> keys) {
        List<String> submittedKeys = SubmittedCollections.copyList(keys);
        return requestRunner.call(() -> {
            ModelsDeletePropertiesRequest request = new ModelsDeletePropertiesRequest().keys(submittedKeys);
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

    private void invalidateGroupListAndNameEntries() {
        GroupCacheKeys.LIST_AND_NAME_PATTERNS.forEach(cache::invalidateAll);
    }
}
