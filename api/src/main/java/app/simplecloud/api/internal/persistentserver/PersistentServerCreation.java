package app.simplecloud.api.internal.persistentserver;

import app.simplecloud.api.internal.blueprint.BlueprintOwnerCreation;
import app.simplecloud.api.internal.config.RequestConfigMapper;
import app.simplecloud.api.web.ApiException;
import app.simplecloud.api.web.apis.PersistentServersApi;
import app.simplecloud.api.web.models.ModelsCreatePersistentServerRequest;
import app.simplecloud.api.web.models.ModelsCreatePersistentServerResponse;

/** The request that creates a persistent server once its own blueprint exists. */
final class PersistentServerCreation implements BlueprintOwnerCreation<ModelsCreatePersistentServerResponse> {

    private final PersistentServersApi persistentServersApi;
    private final String networkId;
    private final ModelsCreatePersistentServerRequest request;
    private final HttpPersistentServerReader httpPersistentServerReader;

    PersistentServerCreation(PersistentServersApi persistentServersApi,
                             String networkId,
                             ModelsCreatePersistentServerRequest request,
                             HttpPersistentServerReader httpPersistentServerReader) {
        this.persistentServersApi = persistentServersApi;
        this.networkId = networkId;
        this.request = request;
        this.httpPersistentServerReader = httpPersistentServerReader;
    }

    @Override
    public String getOwnerKind() {
        return "persistent server";
    }

    @Override
    public String getOwnerName() {
        return request.getName();
    }

    @Override
    public ModelsCreatePersistentServerResponse create(String blueprintId) throws ApiException {
        request.setSource(RequestConfigMapper.mapBlueprintSource(blueprintId));
        return persistentServersApi.createPersistentServer(networkId, request);
    }

    @Override
    public boolean ownerExistsWithBlueprint(String blueprintId) throws ApiException {
        return httpPersistentServerReader.persistentServerExistsWithBlueprint(getOwnerName(), blueprintId);
    }
}
