package app.simplecloud.api.internal.model;

import app.simplecloud.api.group.SourceConfig;
import app.simplecloud.api.group.SourceType;
import app.simplecloud.api.group.WorkflowWhen;
import app.simplecloud.api.group.WorkflowsConfig;
import app.simplecloud.api.web.models.ModelsSourceConfig;
import app.simplecloud.api.web.models.ModelsWorkflowsConfig;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

public final class ServerConfigs {
    private ServerConfigs() {
    }

    public static SourceConfig toSource(ModelsSourceConfig config) {
        SourceConfig result = new SourceConfig();
        String typeStr = config.getType() == null ? null : config.getType().getValue();
        if (typeStr != null) {
            try {
                result.setType(SourceType.valueOf(typeStr.toUpperCase()));
            } catch (IllegalArgumentException ignored) {
            }
        }
        result.setBlueprint(config.getBlueprint());
        result.setImage(config.getImage());
        return result;
    }

    public static WorkflowsConfig toWorkflows(ModelsWorkflowsConfig config) {
        WorkflowsConfig result = new WorkflowsConfig();
        result.setManual(copy(config.getManual()));
        if (config.getWhen() != null) {
            WorkflowWhen when = new WorkflowWhen();
            when.setStart(copy(config.getWhen().getStart()));
            when.setStop(copy(config.getWhen().getStop()));
            result.setWhen(when);
        }
        return result;
    }

    private static @Nullable List<String> copy(@Nullable List<String> workflows) {
        return workflows == null ? null : new ArrayList<>(workflows);
    }
}
