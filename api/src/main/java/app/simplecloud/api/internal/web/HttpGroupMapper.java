package app.simplecloud.api.internal.web;

import app.simplecloud.api.group.Group;
import app.simplecloud.api.internal.model.EditableServerConfigs;
import app.simplecloud.api.internal.model.GroupImpl;
import app.simplecloud.api.internal.model.ServerSettings;
import app.simplecloud.api.web.models.ModelsCreateServerGroupResponse;
import app.simplecloud.api.web.models.ModelsServerGroupInfo;
import app.simplecloud.api.web.models.ModelsServerGroupSummary;
import app.simplecloud.api.web.models.ModelsUpdateServerGroupResponse;

public final class HttpGroupMapper {
    private HttpGroupMapper() {
    }

    public static Group fromSummary(ModelsServerGroupSummary summary) {
        var configs = new EditableServerConfigs(
                HttpServerConfigs.toSource(summary.getSource()), HttpServerConfigs.toWorkflows(summary.getWorkflows()),
                HttpServerConfigs.toDeployment(summary.getDeployment()), HttpServerConfigs.toScaling(summary.getScaling()));
        ServerSettings settings = new ServerSettings(
                summary.getName(), summary.getType(),
                summary.getMinMemory(), summary.getMaxMemory(), summary.getMaxPlayers(),
                summary.getActive(), summary.getPriority(), summary.getTags(), summary.getProperties(),
                configs, summary.getCreatedAt(), summary.getUpdatedAt()
        );
        return new GroupImpl(summary.getServerGroupId(), settings);
    }

    public static Group fromCreateResponse(ModelsCreateServerGroupResponse response) {
        var configs = new EditableServerConfigs(
                HttpServerConfigs.toSource(response.getSource()), HttpServerConfigs.toWorkflows(response.getWorkflows()),
                HttpServerConfigs.toDeployment(response.getDeployment()), HttpServerConfigs.toScaling(response.getScaling()));
        ServerSettings settings = new ServerSettings(
                response.getName(), response.getType(),
                response.getMinMemory(), response.getMaxMemory(), response.getMaxPlayers(),
                response.getActive(), response.getPriority(), response.getTags(), response.getProperties(),
                configs, response.getCreatedAt(), response.getUpdatedAt()
        );
        return new GroupImpl(response.getServerGroupId(), settings);
    }

    public static Group fromUpdateResponse(ModelsUpdateServerGroupResponse response) {
        var configs = new EditableServerConfigs(
                HttpServerConfigs.toSource(response.getSource()), HttpServerConfigs.toWorkflows(response.getWorkflows()),
                HttpServerConfigs.toDeployment(response.getDeployment()), HttpServerConfigs.toScaling(response.getScaling()));
        ServerSettings settings = new ServerSettings(
                response.getName(), response.getType(),
                response.getMinMemory(), response.getMaxMemory(), response.getMaxPlayers(),
                response.getActive(), response.getPriority(), response.getTags(), response.getProperties(),
                configs, response.getCreatedAt(), response.getUpdatedAt()
        );
        return new GroupImpl(response.getServerGroupId(), settings);
    }

    static Group fromInfo(ModelsServerGroupInfo info) {
        ServerSettings settings = ServerSettings.embeddedGroup(
                info.getName(), info.getType(), info.getTags(), info.getProperties(),
                new EmbeddedGroupConfigs(info), info.getCreatedAt(), info.getUpdatedAt()
        );
        return new GroupImpl(info.getId(), settings);
    }
}
