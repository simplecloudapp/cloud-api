package app.simplecloud.api.internal.config;

import app.simplecloud.api.blueprint.CreateBlueprintRequest;
import app.simplecloud.api.group.SourceConfig;
import app.simplecloud.api.group.SourceType;
import app.simplecloud.api.group.WorkflowWhen;
import app.simplecloud.api.group.WorkflowsConfig;
import app.simplecloud.api.web.models.ModelsSourceConfig;
import app.simplecloud.api.web.models.ModelsWorkflowWhen;
import app.simplecloud.api.web.models.ModelsWorkflowsConfig;
import org.jetbrains.annotations.Nullable;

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

    /** @throws IllegalArgumentException if the request names an inline blueprint and also another source */
    public static void validateInlineBlueprintSource(
            @Nullable CreateBlueprintRequest inlineBlueprint,
            @Nullable SourceConfig requestedSource
    ) {
        if (inlineBlueprint == null || requestedSource == null) {
            return;
        }

        if (requestedSource.getType() != null && requestedSource.getType() != SourceType.BLUEPRINT) {
            throw new IllegalArgumentException("createBlueprint requires source.type to be BLUEPRINT when source is provided");
        }
        if (requestedSource.getBlueprint() != null && !requestedSource.getBlueprint().isBlank()) {
            throw new IllegalArgumentException("createBlueprint cannot be combined with source.blueprint");
        }
        if (requestedSource.getImage() != null && !requestedSource.getImage().isBlank()) {
            throw new IllegalArgumentException("createBlueprint cannot be combined with source.image");
        }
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
