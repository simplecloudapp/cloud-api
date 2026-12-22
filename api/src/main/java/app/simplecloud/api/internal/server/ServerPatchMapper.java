package app.simplecloud.api.internal.server;

import app.simplecloud.api.server.UpdateServerRequest;
import app.simplecloud.api.web.models.ModelsPatchServerRequest;

/** Translates a server update into the controller's patch request. */
final class ServerPatchMapper {

    private ServerPatchMapper() {
    }

    static ModelsPatchServerRequest mapPatchRequest(UpdateServerRequest request) {
        ModelsPatchServerRequest patch = new ModelsPatchServerRequest();
        patch.setMinMemory(request.getMinMemory());
        patch.setMaxMemory(request.getMaxMemory());
        patch.setMaxPlayers(request.getMaxPlayers());
        patch.setProperties(request.getProperties());
        if (request.getState() != null) {
            patch.setState(ModelsPatchServerRequest.StateEnum.valueOf(request.getState().name()));
        }
        return patch;
    }
}
