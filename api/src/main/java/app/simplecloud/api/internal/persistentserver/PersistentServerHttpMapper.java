package app.simplecloud.api.internal.persistentserver;

import app.simplecloud.api.group.GroupServerType;
import app.simplecloud.api.group.WorkflowsConfig;
import app.simplecloud.api.internal.config.RequestConfigMapper;
import app.simplecloud.api.internal.config.RequestDefaults;
import app.simplecloud.api.persistentserver.CreatePersistentServerRequest;
import app.simplecloud.api.persistentserver.PersistentServer;
import app.simplecloud.api.persistentserver.UpdatePersistentServerRequest;
import app.simplecloud.api.web.models.ModelsCreatePersistentServerRequest;
import app.simplecloud.api.web.models.ModelsCreatePersistentServerResponse;
import app.simplecloud.api.web.models.ModelsPatchPersistentServerRequest;
import app.simplecloud.api.web.models.ModelsPersistentServerSummary;
import app.simplecloud.api.web.models.ModelsUpdatePersistentServerResponse;

/**
 * Translates persistent server writes into the controller's request models, and its answers into
 * persistent servers.
 */
final class PersistentServerHttpMapper {

    private PersistentServerHttpMapper() {
    }

    /**
     * Maps the requested source. An inline blueprint has no ID yet, so its source replaces this one later.
     */
    static ModelsCreatePersistentServerRequest mapCreateRequest(
            CreatePersistentServerRequest request,
            WorkflowsConfig workflows
    ) {
        GroupServerType type = RequestDefaults.applyTypeDefault(request.getType());

        ModelsCreatePersistentServerRequest result = new ModelsCreatePersistentServerRequest();
        result.setName(request.getName());
        result.setType(ModelsCreatePersistentServerRequest.TypeEnum.valueOf(type.name()));
        result.setMinMemory(request.getMinMemory());
        result.setMaxMemory(request.getMaxMemory());
        result.setMaxPlayers(RequestDefaults.applyMaxPlayersDefault(request.getMaxPlayers()));
        result.setActive(RequestDefaults.applyActiveDefault(request.getActive()));
        result.setPriority(request.getPriority());
        result.setServerhostId(request.getServerhostId());
        result.setProperties(RequestDefaults.applyPropertiesDefault(request.getProperties()));
        result.setTags(RequestDefaults.applyTagsDefault(request.getName(), request.getTags()));
        result.setWorkflows(RequestConfigMapper.mapWorkflows(workflows));
        if (request.getSource() != null) {
            result.setSource(RequestConfigMapper.mapSource(request.getSource()));
        }
        return result;
    }

    static ModelsPatchPersistentServerRequest mapPatchRequest(UpdatePersistentServerRequest request) {
        ModelsPatchPersistentServerRequest patch = new ModelsPatchPersistentServerRequest();
        patch.setName(request.getName());
        patch.setMinMemory(request.getMinMemory());
        patch.setMaxMemory(request.getMaxMemory());
        patch.setMaxPlayers(request.getMaxPlayers());
        patch.setActive(request.getActive());
        patch.setPriority(request.getPriority());
        patch.setServerhostId(request.getServerhostId());
        patch.setProperties(request.getProperties());
        patch.setTags(request.getTags());

        if (request.getType() != null) {
            patch.setType(ModelsPatchPersistentServerRequest.TypeEnum.valueOf(request.getType().name()));
        }
        if (request.getSource() != null) {
            patch.setSource(RequestConfigMapper.mapSource(request.getSource()));
        }
        if (request.getWorkflows() != null) {
            patch.setWorkflows(RequestConfigMapper.mapWorkflows(request.getWorkflows()));
        }
        return patch;
    }

    // The generated create and update responses have the same fields but no common type, so each
    // needs its own copy into the summary that PersistentServerImpl reads.
    static PersistentServer mapCreatedPersistentServer(ModelsCreatePersistentServerResponse response) {
        ModelsPersistentServerSummary summary = new ModelsPersistentServerSummary();
        summary.setPersistentServerId(response.getPersistentServerId());
        summary.setName(response.getName());
        summary.setType(response.getType());
        summary.setMinMemory(response.getMinMemory());
        summary.setMaxMemory(response.getMaxMemory());
        summary.setMaxPlayers(response.getMaxPlayers());
        summary.setActive(response.getActive());
        summary.setPriority(response.getPriority());
        summary.setPlayerCount(response.getPlayerCount());
        summary.setServerhostId(response.getServerhostId());
        summary.setSource(response.getSource());
        summary.setWorkflows(response.getWorkflows());
        summary.setProperties(response.getProperties());
        summary.setTags(response.getTags());
        summary.setCreatedAt(response.getCreatedAt());
        summary.setUpdatedAt(response.getUpdatedAt());
        return new PersistentServerImpl(summary);
    }

    static PersistentServer mapUpdatedPersistentServer(ModelsUpdatePersistentServerResponse response) {
        ModelsPersistentServerSummary summary = new ModelsPersistentServerSummary();
        summary.setPersistentServerId(response.getPersistentServerId());
        summary.setName(response.getName());
        summary.setType(response.getType());
        summary.setMinMemory(response.getMinMemory());
        summary.setMaxMemory(response.getMaxMemory());
        summary.setMaxPlayers(response.getMaxPlayers());
        summary.setActive(response.getActive());
        summary.setPriority(response.getPriority());
        summary.setPlayerCount(response.getPlayerCount());
        summary.setServerhostId(response.getServerhostId());
        summary.setSource(response.getSource());
        summary.setWorkflows(response.getWorkflows());
        summary.setProperties(response.getProperties());
        summary.setTags(response.getTags());
        summary.setCreatedAt(response.getCreatedAt());
        summary.setUpdatedAt(response.getUpdatedAt());
        return new PersistentServerImpl(summary);
    }
}
