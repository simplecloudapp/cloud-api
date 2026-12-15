package app.simplecloud.api.internal.group;

import app.simplecloud.api.group.*;
import app.simplecloud.api.internal.ServerConfigs;
import app.simplecloud.api.web.models.*;
import com.google.gson.Gson;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Map;

public class GroupImpl implements Group {
    private static final Gson GSON = new Gson();
    private final boolean shared;
    private final ModelsServerGroupSummary summaryDelegate;
    private final ModelsServerGroupInfo infoDelegate;
    private DeploymentConfig deployment;
    private ScalingConfig scaling;
    private SourceConfig source;
    private WorkflowsConfig workflows;

    public GroupImpl(ModelsServerGroupSummary delegate) {
        this(delegate, false);
    }

    public static Group fromNetworkCopy(ModelsServerGroupSummary summary) {
        return new GroupImpl(summary, true);
    }

    private GroupImpl(ModelsServerGroupSummary delegate, boolean shared) {
        this.shared = shared;
        this.summaryDelegate = delegate;
        this.infoDelegate = null;
    }

    public GroupImpl(ModelsServerGroupInfo delegate) {
        this.shared = false;
        this.summaryDelegate = null;
        this.infoDelegate = delegate;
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
        if (deployment != null) {
            return deployment;
        }
        ModelsDeploymentConfig config = null;
        if (summaryDelegate != null) {
            config = summaryDelegate.getDeployment();
        } else if (infoDelegate != null) {
            Map<String, Object> deploymentConfig = infoDelegate.getDeploymentConfig();
            String strategy = infoDelegate.getDeploymentStrategy();
            if (deploymentConfig != null && !deploymentConfig.isEmpty()) {
                config = mapToModel(deploymentConfig, ModelsDeploymentConfig.class);
            }
            if (config == null && strategy != null) {
                config = new ModelsDeploymentConfig();
            }
            if (config != null && config.getStrategy() == null && strategy != null) {
                config.setStrategy(strategy);
            }
        }
        if (config == null) {
            return null;
        }
        DeploymentConfig result = convertDeploymentConfig(config);
        if (!shared) {
            deployment = result;
        }
        return result;
    }

    @Override
    @Nullable
    public ScalingConfig getScaling() {
        if (scaling != null) {
            return scaling;
        }
        ModelsScalingConfig config = null;
        if (summaryDelegate != null) {
            config = summaryDelegate.getScaling();
        } else if (infoDelegate != null) {
            Map<String, Object> scalingConfig = infoDelegate.getScalingConfig();
            if (scalingConfig != null && !scalingConfig.isEmpty()) {
                config = mapToModel(scalingConfig, ModelsScalingConfig.class);
            }
        }
        if (config == null) {
            return null;
        }
        ScalingConfig result = convertScalingConfig(config);
        if (!shared) {
            scaling = result;
        }
        return result;
    }

    @Override
    @Nullable
    public SourceConfig getSource() {
        if (source != null) {
            return source;
        }
        ModelsSourceConfig config = null;
        if (summaryDelegate != null) {
            config = summaryDelegate.getSource();
        } else if (infoDelegate != null) {
            ModelsSourceInfo sourceInfo = infoDelegate.getSource();
            if (sourceInfo != null) {
                config = new ModelsSourceConfig();
                config.setType(ModelsSourceConfig.TypeEnum.fromValue(sourceInfo.getType()));
                ModelsBlueprintInfo blueprintInfo = sourceInfo.getBlueprint();
                if (blueprintInfo != null) {
                    config.setBlueprint(blueprintInfo.getId());
                }
                config.setImage(sourceInfo.getImage());
            }
        }
        if (config == null) {
            return null;
        }
        SourceConfig result = ServerConfigs.toSource(config);
        if (!shared) {
            source = result;
        }
        return result;
    }

    @Override
    @Nullable
    public WorkflowsConfig getWorkflows() {
        if (workflows != null) {
            return workflows;
        }
        ModelsWorkflowsConfig config = null;
        if (summaryDelegate != null) {
            config = summaryDelegate.getWorkflows();
        } else if (infoDelegate != null) {
            Map<String, Object> workflowsConfig = infoDelegate.getWorkflowsConfig();
            if (workflowsConfig != null && !workflowsConfig.isEmpty()) {
                config = mapToModel(workflowsConfig, ModelsWorkflowsConfig.class);
            }
        }
        if (config == null) {
            return null;
        }
        WorkflowsConfig result = ServerConfigs.toWorkflows(config);
        if (!shared) {
            workflows = result;
        }
        return result;
    }

    @Override
    @Nullable
    public Map<String, Object> getProperties() {
        if (summaryDelegate != null) {
            return summaryDelegate.getProperties();
        }
        return infoDelegate != null ? infoDelegate.getProperties() : null;
    }

    @Override
    @Nullable
    public List<String> getTags() {
        if (summaryDelegate != null) {
            return summaryDelegate.getTags();
        }
        return infoDelegate != null ? infoDelegate.getTags() : null;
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

    private DeploymentConfig convertDeploymentConfig(ModelsDeploymentConfig config) {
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

    private ScalingConfig convertScalingConfig(ModelsScalingConfig config) {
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

    private <T> T mapToModel(Map<String, Object> source, Class<T> type) {
        return GSON.fromJson(GSON.toJson(source), type);
    }
}
