package app.simplecloud.api.internal.group;

import app.simplecloud.api.group.*;
import app.simplecloud.api.internal.ReadOnlyCopies;
import app.simplecloud.api.web.models.ModelsServerGroupInfo;
import app.simplecloud.api.web.models.ModelsServerGroupSummary;
import com.google.gson.Gson;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * A group read over HTTP or received in an event. Groups are shared through the query cache, so the properties and
 * tags are read-only, and each configuration getter returns a new object the caller may change.
 */
public class GroupImpl implements app.simplecloud.api.group.Group {
    private static final Gson GSON = new Gson();
    private final ModelsServerGroupSummary summaryDelegate;
    private final ModelsServerGroupInfo infoDelegate;
    private final @Nullable Map<String, Object> properties;
    private final @Nullable List<String> tags;

    public GroupImpl(ModelsServerGroupSummary delegate) {
        this.summaryDelegate = delegate;
        this.infoDelegate = null;
        this.properties = delegate.getProperties() == null ? null : ReadOnlyCopies.ofJsonObject(delegate.getProperties());
        this.tags = delegate.getTags() == null ? null : ReadOnlyCopies.ofList(delegate.getTags());
    }

    public GroupImpl(ModelsServerGroupInfo delegate) {
        this.summaryDelegate = null;
        this.infoDelegate = delegate;
        this.properties = delegate.getProperties() == null ? null : ReadOnlyCopies.ofJsonObject(delegate.getProperties());
        this.tags = delegate.getTags() == null ? null : ReadOnlyCopies.ofList(delegate.getTags());
    }

    @Override
    public String getServerGroupId() {
        if (summaryDelegate != null) {
            String id = summaryDelegate.getServerGroupId();
            if (id == null) {
                throw new IllegalStateException("Server group ID is null");
            }
            return id;
        }
        if (infoDelegate != null) {
            String id = infoDelegate.getId();
            if (id == null) {
                throw new IllegalStateException("Server group ID is null");
            }
            return id;
        }
        throw new IllegalStateException("No delegate available");
    }

    @Override
    public String getName() {
        String name = null;
        if (summaryDelegate != null) {
            name = summaryDelegate.getName();
        } else if (infoDelegate != null) {
            name = infoDelegate.getName();
        }
        if (name == null) {
            throw new IllegalStateException("Group name is null");
        }
        return name;
    }

    @Override
    @Nullable
    public Integer getMinMemory() {
        if (summaryDelegate != null) {
            return summaryDelegate.getMinMemory();
        }
        return null;
    }

    @Override
    @Nullable
    public Integer getMaxMemory() {
        if (summaryDelegate != null) {
            return summaryDelegate.getMaxMemory();
        }
        return null;
    }

    @Override
    @Nullable
    public Integer getMaxPlayers() {
        if (summaryDelegate != null) {
            return summaryDelegate.getMaxPlayers();
        }
        return null;
    }

    @Override
    @Nullable
    public Boolean isActive() {
        if (summaryDelegate != null) {
            return summaryDelegate.getActive();
        }
        return null;
    }

    @Override
    @Nullable
    public Integer getPriority() {
        if (summaryDelegate != null) {
            return summaryDelegate.getPriority();
        }
        return null;
    }

    @Override
    @Nullable
    public DeploymentConfig getDeployment() {
        app.simplecloud.api.web.models.ModelsDeploymentConfig config = null;
        if (summaryDelegate != null) {
            config = summaryDelegate.getDeployment();
        } else if (infoDelegate != null) {
            Map<String, Object> deploymentConfig = infoDelegate.getDeploymentConfig();
            String strategy = infoDelegate.getDeploymentStrategy();
            if (deploymentConfig != null && !deploymentConfig.isEmpty()) {
                config = mapToModel(deploymentConfig, app.simplecloud.api.web.models.ModelsDeploymentConfig.class);
            }
            if (config == null && strategy != null) {
                config = new app.simplecloud.api.web.models.ModelsDeploymentConfig();
            }
            if (config != null && config.getStrategy() == null && strategy != null) {
                config.setStrategy(strategy);
            }
        }
        return config == null ? null : convertDeploymentConfig(config);
    }

    @Override
    @Nullable
    public ScalingConfig getScaling() {
        app.simplecloud.api.web.models.ModelsScalingConfig config = null;
        if (summaryDelegate != null) {
            config = summaryDelegate.getScaling();
        } else if (infoDelegate != null) {
            Map<String, Object> scalingConfig = infoDelegate.getScalingConfig();
            if (scalingConfig != null && !scalingConfig.isEmpty()) {
                config = mapToModel(scalingConfig, app.simplecloud.api.web.models.ModelsScalingConfig.class);
            }
        }
        return config == null ? null : convertScalingConfig(config);
    }

    @Override
    @Nullable
    public SourceConfig getSource() {
        app.simplecloud.api.web.models.ModelsSourceConfig config = null;
        if (summaryDelegate != null) {
            config = summaryDelegate.getSource();
        } else if (infoDelegate != null) {
            app.simplecloud.api.web.models.ModelsSourceInfo sourceInfo = infoDelegate.getSource();
            if (sourceInfo != null) {
                config = new app.simplecloud.api.web.models.ModelsSourceConfig();
                config.setType(app.simplecloud.api.web.models.ModelsSourceConfig.TypeEnum.fromValue(sourceInfo.getType()));
                app.simplecloud.api.web.models.ModelsBlueprintInfo blueprintInfo = sourceInfo.getBlueprint();
                if (blueprintInfo != null) {
                    config.setBlueprint(blueprintInfo.getId());
                }
                config.setImage(sourceInfo.getImage());
            }
        }
        return config == null ? null : convertSourceConfig(config);
    }

    @Override
    @Nullable
    public WorkflowsConfig getWorkflows() {
        app.simplecloud.api.web.models.ModelsWorkflowsConfig config = null;
        if (summaryDelegate != null) {
            config = summaryDelegate.getWorkflows();
        } else if (infoDelegate != null) {
            Map<String, Object> workflowsConfig = infoDelegate.getWorkflowsConfig();
            if (workflowsConfig != null && !workflowsConfig.isEmpty()) {
                config = mapToModel(workflowsConfig, app.simplecloud.api.web.models.ModelsWorkflowsConfig.class);
            }
        }
        return config == null ? null : convertWorkflowsConfig(config);
    }

    @Override
    @Nullable
    public Map<String, Object> getProperties() {
        return properties;
    }

    @Override
    @Nullable
    public List<String> getTags() {
        return tags;
    }

    @Override
    public GroupServerType getType() {
        String typeStr = null;
        if (summaryDelegate != null) {
            typeStr = summaryDelegate.getType();
        } else if (infoDelegate != null) {
            typeStr = infoDelegate.getType();
        }
        if (typeStr == null) {
            throw new IllegalStateException("Group type is null");
        }
        try {
            return GroupServerType.valueOf(typeStr);
        } catch (IllegalArgumentException e) {
            throw new IllegalStateException("Invalid group type: " + typeStr, e);
        }
    }

    @Override
    public String getCreatedAt() {
        String createdAt = null;
        if (summaryDelegate != null) {
            createdAt = summaryDelegate.getCreatedAt();
        } else if (infoDelegate != null) {
            createdAt = infoDelegate.getCreatedAt();
        }
        if (createdAt == null) {
            throw new IllegalStateException("Created at timestamp is null");
        }
        return createdAt;
    }

    @Override
    public String getUpdatedAt() {
        String updatedAt = null;
        if (summaryDelegate != null) {
            updatedAt = summaryDelegate.getUpdatedAt();
        } else if (infoDelegate != null) {
            updatedAt = infoDelegate.getUpdatedAt();
        }
        if (updatedAt == null) {
            throw new IllegalStateException("Updated at timestamp is null");
        }
        return updatedAt;
    }

    private DeploymentConfig convertDeploymentConfig(app.simplecloud.api.web.models.ModelsDeploymentConfig config) {
        DeploymentConfig result = new DeploymentConfig();
        String strategyStr = config.getStrategy();
        if (strategyStr != null) {
            try {
                result.setStrategy(DeploymentStrategy.valueOf(strategyStr.toUpperCase()));
            } catch (IllegalArgumentException ignored) {
            }
        }
        if (config.getHosts() != null) {
            DeploymentHost[] hosts = config.getHosts().stream()
                    .map(h -> {
                        DeploymentHost host = new DeploymentHost();
                        host.setName(h.getName());
                        host.setPriority(h.getPriority() != null ? h.getPriority() : 0);
                        return host;
                    })
                    .toArray(DeploymentHost[]::new);
            result.setHosts(hosts);
        }
        return result;
    }

    private ScalingConfig convertScalingConfig(app.simplecloud.api.web.models.ModelsScalingConfig config) {
        ScalingConfig result = new ScalingConfig();
        result.setAvailableSlots(config.getAvailableSlots() != null ? config.getAvailableSlots() : 0);
        result.setMaxServers(config.getMaxServers() != null ? config.getMaxServers() : 0);
        result.setMinServers(config.getMinServers() != null ? config.getMinServers() : 0);
        if (config.getPlayerThreshold() != null) {
            result.setPlayerThreshold(config.getPlayerThreshold().doubleValue());
        }
        if (config.getScalingMode() != null) {
            ScalingMode scalingMode = convertScalingMode(config.getScalingMode().getValue());
            if (scalingMode != null) {
                result.setScalingMode(scalingMode);
            }
        }
        if (config.getScaleDown() != null) {
            ScaleDownConfig scaleDown = new ScaleDownConfig();
            scaleDown.setIdleTime(config.getScaleDown().getIdleTime());
            if (config.getScaleDown().getIgnorePlayers() != null) {
                scaleDown.setIgnorePlayers(config.getScaleDown().getIgnorePlayers());
            }
            result.setScaleDown(scaleDown);
        }
        return result;
    }

    @Nullable
    private ScalingMode convertScalingMode(String scalingMode) {
        return switch (scalingMode) {
            case "SLOTS" -> ScalingMode.SLOTS;
            case "SERVERS" -> ScalingMode.PLAYERS;
            default -> null;
        };
    }

    private SourceConfig convertSourceConfig(app.simplecloud.api.web.models.ModelsSourceConfig config) {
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

    private WorkflowsConfig convertWorkflowsConfig(app.simplecloud.api.web.models.ModelsWorkflowsConfig config) {
        WorkflowsConfig result = new WorkflowsConfig();
        result.setManual(copyOf(config.getManual()));
        if (config.getWhen() != null) {
            WorkflowWhen when = new WorkflowWhen();
            when.setStart(copyOf(config.getWhen().getStart()));
            when.setStop(copyOf(config.getWhen().getStop()));
            result.setWhen(when);
        }
        return result;
    }

    private static @Nullable List<String> copyOf(@Nullable List<String> values) {
        return values == null ? null : new ArrayList<>(values);
    }

    private <T> T mapToModel(Map<String, Object> source, Class<T> type) {
        return GSON.fromJson(GSON.toJson(source), type);
    }
}
