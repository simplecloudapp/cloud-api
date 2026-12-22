package app.simplecloud.api.internal.persistentserver;

import app.simplecloud.api.internal.blueprint.BlueprintOwner;
import app.simplecloud.api.internal.config.RequestConfigMapper;
import app.simplecloud.api.web.ApiException;
import app.simplecloud.api.web.apis.PersistentServersApi;
import app.simplecloud.api.web.models.ModelsCreatePersistentServerRequest;
import app.simplecloud.api.web.models.ModelsCreatePersistentServerResponse;

/** A persistent server that is about to be created together with its own blueprint. */
final class NewPersistentServer implements BlueprintOwner<ModelsCreatePersistentServerResponse> {

    private final PersistentServersApi persistentServersApi;
    private final String networkId;
    private final ModelsCreatePersistentServerRequest request;
    private final HttpPersistentServerReader httpPersistentServerReader;

    NewPersistentServer(PersistentServersApi persistentServersApi,
                        String networkId,
                        ModelsCreatePersistentServerRequest request,
                        HttpPersistentServerReader httpPersistentServerReader) {
        this.persistentServersApi = persistentServersApi;
        this.networkId = networkId;
        this.request = request;
        this.httpPersistentServerReader = httpPersistentServerReader;
    }

    @Override
    public String getKind() {
        return "persistent server";
    }

    @Override
    public String getName() {
        return request.getName();
    }

    @Override
    public ModelsCreatePersistentServerResponse createWithBlueprint(String blueprintId) throws ApiException {
        request.setSource(RequestConfigMapper.mapBlueprintSource(blueprintId));
        return persistentServersApi.createPersistentServer(networkId, request);
    }

    @Override
    public boolean existsWithBlueprint(String blueprintId) throws ApiException {
        return httpPersistentServerReader.persistentServerExistsWithBlueprint(getName(), blueprintId);
    }
}
