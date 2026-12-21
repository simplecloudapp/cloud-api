package app.simplecloud.api.internal.config;

import app.simplecloud.api.group.SourceConfig;
import app.simplecloud.api.group.WorkflowWhen;
import app.simplecloud.api.group.WorkflowsConfig;
import app.simplecloud.api.web.models.ModelsSourceConfig;
import app.simplecloud.api.web.models.ModelsWorkflowWhen;
import app.simplecloud.api.web.models.ModelsWorkflowsConfig;

/** Translates the configuration that groups and persistent servers share into controller requests. */
public final class RequestConfigMapper {

    private RequestConfigMapper() {
    }

    public static ModelsSourceConfig mapSource(SourceConfig source) {
        ModelsSourceConfig result = new ModelsSourceConfig();
        if (source.getType() != null) {
            result.setType(ModelsSourceConfig.TypeEnum.valueOf(source.getType().name()));
        }
        result.setBlueprint(source.getBlueprint());
        result.setImage(source.getImage());
        return result;
    }

    public static ModelsSourceConfig mapBlueprintSource(String blueprintId) {
        return new ModelsSourceConfig().type(ModelsSourceConfig.TypeEnum.BLUEPRINT).blueprint(blueprintId);
    }

    public static ModelsWorkflowsConfig mapWorkflows(WorkflowsConfig workflows) {
        ModelsWorkflowsConfig result = new ModelsWorkflowsConfig();
        result.setManual(workflows.getManual());

        WorkflowWhen when = workflows.getWhen();
        if (when != null) {
            result.setWhen(new ModelsWorkflowWhen().start(when.getStart()).stop(when.getStop()));
        }
        return result;
    }
}
