package app.simplecloud.api.internal;

import app.simplecloud.api.group.DeploymentConfig;
import app.simplecloud.api.group.DeploymentHost;
import app.simplecloud.api.group.ScaleDownConfig;
import app.simplecloud.api.group.ScalingConfig;
import app.simplecloud.api.group.SourceConfig;
import app.simplecloud.api.group.WorkflowWhen;
import app.simplecloud.api.group.WorkflowsConfig;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Detached copies of the configuration objects that groups and persistent servers return. The objects have setters,
 * and the groups and persistent servers are shared, so each getter returns a copy the caller may change.
 */
public final class ConfigCopies {

    private ConfigCopies() {
    }

    public static @Nullable DeploymentConfig copyOf(@Nullable DeploymentConfig config) {
        if (config == null) {
            return null;
        }
        DeploymentConfig copy = new DeploymentConfig();
        copy.setStrategy(config.getStrategy());
        copy.setHosts(copyOf(config.getHosts()));
        return copy;
    }

    public static @Nullable ScalingConfig copyOf(@Nullable ScalingConfig config) {
        if (config == null) {
            return null;
        }
        ScalingConfig copy = new ScalingConfig();
        copy.setAvailableSlots(config.getAvailableSlots());
        copy.setMaxServers(config.getMaxServers());
        copy.setMinServers(config.getMinServers());
        if (config.hasPlayerThreshold()) {
            copy.setPlayerThreshold(config.getPlayerThreshold());
        }
        copy.setScaleDown(copyOf(config.getScaleDown()));
        copy.setScalingMode(config.getScalingMode());
        return copy;
    }

    public static @Nullable SourceConfig copyOf(@Nullable SourceConfig config) {
        if (config == null) {
            return null;
        }
        SourceConfig copy = new SourceConfig();
        copy.setType(config.getType());
        copy.setBlueprint(config.getBlueprint());
        copy.setImage(config.getImage());
        return copy;
    }

    public static @Nullable WorkflowsConfig copyOf(@Nullable WorkflowsConfig config) {
        if (config == null) {
            return null;
        }
        WorkflowsConfig copy = new WorkflowsConfig();
        copy.setManual(copyOf(config.getManual()));
        copy.setWhen(copyOf(config.getWhen()));
        return copy;
    }

    private static DeploymentHost @Nullable [] copyOf(DeploymentHost @Nullable [] hosts) {
        if (hosts == null) {
            return null;
        }
        DeploymentHost[] copies = new DeploymentHost[hosts.length];
        for (int i = 0; i < hosts.length; i++) {
            copies[i] = copyOf(hosts[i]);
        }
        return copies;
    }

    private static @Nullable DeploymentHost copyOf(@Nullable DeploymentHost host) {
        if (host == null) {
            return null;
        }
        DeploymentHost copy = new DeploymentHost();
        copy.setName(host.getName());
        copy.setPriority(host.getPriority());
        return copy;
    }

    private static @Nullable ScaleDownConfig copyOf(@Nullable ScaleDownConfig config) {
        if (config == null) {
            return null;
        }
        ScaleDownConfig copy = new ScaleDownConfig();
        copy.setIdleTime(config.getIdleTime());
        if (config.hasIgnorePlayers()) {
            copy.setIgnorePlayers(config.isIgnorePlayers());
        }
        return copy;
    }

    private static @Nullable WorkflowWhen copyOf(@Nullable WorkflowWhen when) {
        if (when == null) {
            return null;
        }
        WorkflowWhen copy = new WorkflowWhen();
        copy.setStart(copyOf(when.getStart()));
        copy.setStop(copyOf(when.getStop()));
        return copy;
    }

    private static @Nullable List<String> copyOf(@Nullable List<String> values) {
        return values == null ? null : new ArrayList<>(values);
    }
}
