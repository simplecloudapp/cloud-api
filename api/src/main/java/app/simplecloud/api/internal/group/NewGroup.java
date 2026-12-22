package app.simplecloud.api.internal.group;

import app.simplecloud.api.internal.blueprint.BlueprintOwner;
import app.simplecloud.api.internal.config.RequestConfigMapper;
import app.simplecloud.api.web.ApiException;
import app.simplecloud.api.web.apis.ServerGroupsApi;
import app.simplecloud.api.web.models.ModelsCreateServerGroupRequest;
import app.simplecloud.api.web.models.ModelsCreateServerGroupResponse;

/** A group that is about to be created together with its own blueprint. */
final class NewGroup implements BlueprintOwner<ModelsCreateServerGroupResponse> {

    private final ServerGroupsApi serverGroupsApi;
    private final String networkId;
    private final ModelsCreateServerGroupRequest request;
    private final HttpGroupReader httpGroupReader;

    NewGroup(ServerGroupsApi serverGroupsApi,
             String networkId,
             ModelsCreateServerGroupRequest request,
             HttpGroupReader httpGroupReader) {
        this.serverGroupsApi = serverGroupsApi;
        this.networkId = networkId;
        this.request = request;
        this.httpGroupReader = httpGroupReader;
    }

    @Override
    public String getKind() {
        return "group";
    }

    @Override
    public String getName() {
        return request.getName();
    }

    @Override
    public ModelsCreateServerGroupResponse createWithBlueprint(String blueprintId) throws ApiException {
        request.setSource(RequestConfigMapper.mapBlueprintSource(blueprintId));
        return serverGroupsApi.createServerGroup(networkId, request);
    }

    @Override
    public boolean existsWithBlueprint(String blueprintId) throws ApiException {
        return httpGroupReader.groupExistsWithBlueprint(getName(), blueprintId);
    }
}
