package app.simplecloud.api.internal.web;

import app.simplecloud.api.internal.model.EditableServerConfigs;
import app.simplecloud.api.internal.model.PersistentServerImpl;
import app.simplecloud.api.internal.model.ServerSettings;
import app.simplecloud.api.persistentserver.PersistentServer;
import app.simplecloud.api.web.models.ModelsCreatePersistentServerResponse;
import app.simplecloud.api.web.models.ModelsPersistentServerInfo;
import app.simplecloud.api.web.models.ModelsPersistentServerSummary;
import app.simplecloud.api.web.models.ModelsUpdatePersistentServerResponse;

public final class HttpPersistentServerMapper {
    private HttpPersistentServerMapper() {
    }

    public static PersistentServer fromSummary(ModelsPersistentServerSummary summary) {
        var configs = new EditableServerConfigs(
                HttpServerConfigs.toSource(summary.getSource()), HttpServerConfigs.toWorkflows(summary.getWorkflows()));
        ServerSettings settings = new ServerSettings(
                summary.getName(), summary.getType(),
                summary.getMinMemory(), summary.getMaxMemory(), summary.getMaxPlayers(),
                summary.getActive(), summary.getPriority(), summary.getTags(), summary.getProperties(),
                configs, summary.getCreatedAt(), summary.getUpdatedAt()
        );
        int playerCount = summary.getPlayerCount() == null ? 0 : summary.getPlayerCount();
        return new PersistentServerImpl(summary.getPersistentServerId(), settings, summary.getServerhostId(), playerCount);
    }

    public static PersistentServer fromCreateResponse(ModelsCreatePersistentServerResponse response) {
        var configs = new EditableServerConfigs(
                HttpServerConfigs.toSource(response.getSource()), HttpServerConfigs.toWorkflows(response.getWorkflows()));
        ServerSettings settings = new ServerSettings(
                response.getName(), response.getType(),
                response.getMinMemory(), response.getMaxMemory(), response.getMaxPlayers(),
                response.getActive(), response.getPriority(), response.getTags(), response.getProperties(),
                configs, response.getCreatedAt(), response.getUpdatedAt()
        );
        int playerCount = response.getPlayerCount() == null ? 0 : response.getPlayerCount();
        return new PersistentServerImpl(response.getPersistentServerId(), settings, response.getServerhostId(), playerCount);
    }

    public static PersistentServer fromUpdateResponse(ModelsUpdatePersistentServerResponse response) {
        var configs = new EditableServerConfigs(
                HttpServerConfigs.toSource(response.getSource()), HttpServerConfigs.toWorkflows(response.getWorkflows()));
        ServerSettings settings = new ServerSettings(
                response.getName(), response.getType(),
                response.getMinMemory(), response.getMaxMemory(), response.getMaxPlayers(),
                response.getActive(), response.getPriority(), response.getTags(), response.getProperties(),
                configs, response.getCreatedAt(), response.getUpdatedAt()
        );
        int playerCount = response.getPlayerCount() == null ? 0 : response.getPlayerCount();
        return new PersistentServerImpl(response.getPersistentServerId(), settings, response.getServerhostId(), playerCount);
    }

    public static PersistentServer fromInfo(ModelsPersistentServerInfo info) {
        var configs = new EditableServerConfigs(
                HttpServerConfigs.toSource(info.getSource()), HttpServerConfigs.toWorkflows(info.getWorkflows()));
        ServerSettings settings = new ServerSettings(
                info.getName(), info.getType(),
                info.getMinMemory(), info.getMaxMemory(), info.getMaxPlayers(),
                info.getActive(), null, info.getTags(), info.getProperties(),
                configs, info.getCreatedAt(), info.getUpdatedAt()
        );
        return new PersistentServerImpl(info.getId(), settings, info.getServerhostId(), 0);
    }
}
