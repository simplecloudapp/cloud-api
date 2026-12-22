package app.simplecloud.api.internal.group;

import app.simplecloud.api.internal.blueprint.BlueprintOwnerCreation;
import app.simplecloud.api.internal.config.RequestConfigMapper;
import app.simplecloud.api.web.ApiException;
import app.simplecloud.api.web.apis.ServerGroupsApi;
import app.simplecloud.api.web.models.ModelsCreateServerGroupRequest;
import app.simplecloud.api.web.models.ModelsCreateServerGroupResponse;

/** The request that creates a group once its own blueprint exists. */
final class GroupCreation implements BlueprintOwnerCreation<ModelsCreateServerGroupResponse> {

    private final ServerGroupsApi serverGroupsApi;
    private final String networkId;
    private final ModelsCreateServerGroupRequest request;
    private final HttpGroupReader httpGroupReader;

    GroupCreation(ServerGroupsApi serverGroupsApi,
                  String networkId,
                  ModelsCreateServerGroupRequest request,
                  HttpGroupReader httpGroupReader) {
        this.serverGroupsApi = serverGroupsApi;
        this.networkId = networkId;
        this.request = request;
        this.httpGroupReader = httpGroupReader;
    }

    @Override
    public String getOwnerKind() {
        return "group";
    }

    @Override
    public String getOwnerName() {
        return request.getName();
    }

    @Override
    public ModelsCreateServerGroupResponse create(String blueprintId) throws ApiException {
        request.setSource(RequestConfigMapper.mapBlueprintSource(blueprintId));
        return serverGroupsApi.createServerGroup(networkId, request);
    }

    @Override
    public boolean ownerExistsWithBlueprint(String blueprintId) throws ApiException {
        return httpGroupReader.groupExistsWithBlueprint(getOwnerName(), blueprintId);
    }
}
