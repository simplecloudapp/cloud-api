package app.simplecloud.api.internal.group;

import app.simplecloud.api.group.CreateGroupRequest;
import app.simplecloud.api.group.DeploymentConfig;
import app.simplecloud.api.group.DeploymentHost;
import app.simplecloud.api.group.DeploymentStrategy;
import app.simplecloud.api.group.Group;
import app.simplecloud.api.group.GroupServerType;
import app.simplecloud.api.group.ScaleDownConfig;
import app.simplecloud.api.group.ScalingConfig;
import app.simplecloud.api.group.ScalingMode;
import app.simplecloud.api.group.UpdateGroupRequest;
import app.simplecloud.api.group.WorkflowsConfig;
import app.simplecloud.api.internal.config.RequestConfigMapper;
import app.simplecloud.api.internal.create.CreateRequestDefaults;
import app.simplecloud.api.web.models.ModelsCreateServerGroupRequest;
import app.simplecloud.api.web.models.ModelsCreateServerGroupResponse;
import app.simplecloud.api.web.models.ModelsDeploymentConfig;
import app.simplecloud.api.web.models.ModelsDeploymentHost;
import app.simplecloud.api.web.models.ModelsPatchServerGroupRequest;
import app.simplecloud.api.web.models.ModelsScaleDownConfig;
import app.simplecloud.api.web.models.ModelsScalingConfig;
import app.simplecloud.api.web.models.ModelsScalingMode;
import app.simplecloud.api.web.models.ModelsServerGroupSummary;
import app.simplecloud.api.web.models.ModelsUpdateServerGroupResponse;

import java.math.BigDecimal;

/** Translates group writes into the controller's request models, and its answers into groups. */
final class GroupWriteMapper {

    private final CreateRequestDefaults defaults;

    GroupWriteMapper(CreateRequestDefaults defaults) {
        this.defaults = defaults;
    }

    /**
     * Maps the requested source. An inline blueprint has no ID yet, so its source replaces this one later.
     *
     * @throws IllegalArgumentException if the controller does not support a requested setting
     */
    ModelsCreateServerGroupRequest mapCreateRequest(CreateGroupRequest request, WorkflowsConfig workflows) {
        GroupServerType type = defaults.typeOrDefault(request.getType());
        DeploymentConfig deployment = defaults.applyDeploymentDefaults(request.getDeployment());
        ScalingConfig scaling = defaults.applyScalingDefaults(request.getScaling());

        ModelsCreateServerGroupRequest result = new ModelsCreateServerGroupRequest();
        result.setName(request.getName());
        result.setType(ModelsCreateServerGroupRequest.TypeEnum.valueOf(type.name()));
        result.setMinMemory(request.getMinMemory());
        result.setMaxMemory(request.getMaxMemory());
        result.setMaxPlayers(defaults.maxPlayersOrDefault(request.getMaxPlayers()));
        result.setActive(defaults.activeOrDefault(request.getActive()));
        result.setPriority(request.getPriority());
        result.setProperties(defaults.propertiesOrDefault(request.getProperties()));
        result.setTags(defaults.tagsOrDefault(request.getName(), request.getTags()));
        result.setDeployment(mapDeployment(deployment));
        result.setScaling(mapScaling(scaling));
        result.setWorkflows(RequestConfigMapper.mapWorkflows(workflows));
        if (request.getSource() != null) {
            result.setSource(RequestConfigMapper.mapSource(request.getSource()));
        }
        return result;
    }

    /** @throws IllegalArgumentException if the controller does not support a requested setting */
    ModelsPatchServerGroupRequest mapPatchRequest(UpdateGroupRequest request) {
        ModelsPatchServerGroupRequest patch = new ModelsPatchServerGroupRequest();
        patch.setName(request.getName());
        patch.setMinMemory(request.getMinMemory());
        patch.setMaxMemory(request.getMaxMemory());
        patch.setMaxPlayers(request.getMaxPlayers());
        patch.setActive(request.getActive());
        patch.setPriority(request.getPriority());
        patch.setProperties(request.getProperties());
        patch.setTags(request.getTags());

        if (request.getType() != null) {
            patch.setType(ModelsPatchServerGroupRequest.TypeEnum.valueOf(request.getType().name()));
        }
        if (request.getDeployment() != null) {
            patch.setDeployment(mapDeployment(request.getDeployment()));
        }
        if (request.getScaling() != null) {
            // The controller replaces the whole scaling config, so unset fields need their defaults here too.
            patch.setScaling(mapScaling(defaults.applyScalingDefaults(request.getScaling())));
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
    // needs its own copy into the summary that GroupImpl reads.
    Group mapCreatedGroup(ModelsCreateServerGroupResponse response) {
        ModelsServerGroupSummary summary = new ModelsServerGroupSummary();
        summary.setServerGroupId(response.getServerGroupId());
        summary.setName(response.getName());
        summary.setType(response.getType());
        summary.setMinMemory(response.getMinMemory());
        summary.setMaxMemory(response.getMaxMemory());
        summary.setMaxPlayers(response.getMaxPlayers());
        summary.setActive(response.getActive());
        summary.setPriority(response.getPriority());
        summary.setDeployment(response.getDeployment());
        summary.setScaling(response.getScaling());
        summary.setSource(response.getSource());
        summary.setWorkflows(response.getWorkflows());
        summary.setProperties(response.getProperties());
        summary.setTags(response.getTags());
        summary.setCreatedAt(response.getCreatedAt());
        summary.setUpdatedAt(response.getUpdatedAt());
        return new GroupImpl(summary);
    }

    Group mapUpdatedGroup(ModelsUpdateServerGroupResponse response) {
        ModelsServerGroupSummary summary = new ModelsServerGroupSummary();
        summary.setServerGroupId(response.getServerGroupId());
        summary.setName(response.getName());
        summary.setType(response.getType());
        summary.setMinMemory(response.getMinMemory());
        summary.setMaxMemory(response.getMaxMemory());
        summary.setMaxPlayers(response.getMaxPlayers());
        summary.setActive(response.getActive());
        summary.setPriority(response.getPriority());
        summary.setDeployment(response.getDeployment());
        summary.setScaling(response.getScaling());
        summary.setSource(response.getSource());
        summary.setWorkflows(response.getWorkflows());
        summary.setProperties(response.getProperties());
        summary.setTags(response.getTags());
        summary.setCreatedAt(response.getCreatedAt());
        summary.setUpdatedAt(response.getUpdatedAt());
        return new GroupImpl(summary);
    }

    private static ModelsDeploymentConfig mapDeployment(DeploymentConfig deployment) {
        ModelsDeploymentConfig result = new ModelsDeploymentConfig();
        if (deployment.getStrategy() != null) {
            result.setStrategy(mapDeploymentStrategy(deployment.getStrategy()));
        }
        if (deployment.getHosts() != null) {
            for (DeploymentHost host : deployment.getHosts()) {
                result.addHostsItem(new ModelsDeploymentHost().name(host.getName()).priority(host.getPriority()));
            }
        }
        return result;
    }

    private static String mapDeploymentStrategy(DeploymentStrategy strategy) {
        return switch (strategy) {
            case WHITELIST -> "whitelist";
            case BLACKLIST -> "blacklist";
            case RANDOM, PRIORITY, ROUND_ROBIN -> throw new IllegalArgumentException(
                    "DeploymentStrategy." + strategy.name() + " is not supported by the controller REST API. Supported strategies are WHITELIST and BLACKLIST."
            );
        };
    }

    private static ModelsScalingConfig mapScaling(ScalingConfig scaling) {
        ModelsScalingConfig result = new ModelsScalingConfig();
        result.setAvailableSlots(scaling.getAvailableSlots());
        result.setMaxServers(scaling.getMaxServers());
        result.setMinServers(scaling.getMinServers());
        result.setPlayerThreshold(BigDecimal.valueOf(scaling.getPlayerThreshold()));
        if (scaling.getScalingMode() != null) {
            result.setScalingMode(mapScalingMode(scaling.getScalingMode()));
        }

        ScaleDownConfig scaleDown = scaling.getScaleDown();
        if (scaleDown != null) {
            result.setScaleDown(new ModelsScaleDownConfig()
                    .idleTime(scaleDown.getIdleTime())
                    .ignorePlayers(scaleDown.isIgnorePlayers()));
        }
        return result;
    }

    private static ModelsScalingMode mapScalingMode(ScalingMode scalingMode) {
        return switch (scalingMode) {
            case SLOTS -> ModelsScalingMode.fromValue("SLOTS");
            case PLAYERS -> ModelsScalingMode.fromValue("SERVERS");
            case MANUAL -> throw new IllegalArgumentException(
                    "ScalingMode.MANUAL is not supported by the controller REST API. Supported modes are SLOTS and PLAYERS."
            );
        };
    }
}
