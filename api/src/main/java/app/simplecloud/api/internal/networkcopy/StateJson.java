package app.simplecloud.api.internal.networkcopy;

import app.simplecloud.api.group.DeploymentConfig;
import app.simplecloud.api.group.DeploymentHost;
import app.simplecloud.api.group.DeploymentStrategy;
import app.simplecloud.api.group.ScaleDownConfig;
import app.simplecloud.api.group.ScalingConfig;
import app.simplecloud.api.group.ScalingMode;
import app.simplecloud.api.group.WorkflowWhen;
import app.simplecloud.api.group.WorkflowsConfig;
import app.simplecloud.api.internal.ReadOnlyCopies;
import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.reflect.TypeToken;
import com.google.protobuf.ByteString;
import org.jetbrains.annotations.Nullable;

import java.lang.reflect.Type;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Reads the JSON values in the Controller's state messages into the values plugins receive. The Controller encodes
 * them as its HTTP API encodes the same columns, so they read as HTTP results read.
 */
final class StateJson {

    private static final Gson GSON = new Gson();
    private static final Type JSON_OBJECT = new TypeToken<Map<String, Object>>() {
    }.getType();

    private StateJson() {
    }

    /**
     * Reads properties as the generated HTTP client reads them, for example with every number as a {@code Double}.
     */
    static @Nullable Map<String, Object> readProperties(ByteString json) throws UnreadableStateException {
        Map<String, Object> properties;
        try {
            properties = GSON.fromJson(json.toStringUtf8(), JSON_OBJECT);
        } catch (RuntimeException e) {
            throw new UnreadableStateException("Malformed properties JSON", e);
        }
        return properties == null ? null : ReadOnlyCopies.ofJsonObject(properties);
    }

    static @Nullable DeploymentConfig readDeployment(ByteString json) throws UnreadableStateException {
        try {
            JsonObject object = parseObject(json);
            return object == null ? null : toDeployment(object);
        } catch (RuntimeException e) {
            throw new UnreadableStateException("Malformed deployment JSON", e);
        }
    }

    static @Nullable ScalingConfig readScaling(ByteString json) throws UnreadableStateException {
        try {
            JsonObject object = parseObject(json);
            return object == null ? null : toScaling(object);
        } catch (RuntimeException e) {
            throw new UnreadableStateException("Malformed scaling JSON", e);
        }
    }

    static @Nullable WorkflowsConfig readWorkflows(ByteString json) throws UnreadableStateException {
        try {
            JsonObject object = parseObject(json);
            return object == null ? null : toWorkflows(object);
        } catch (RuntimeException e) {
            throw new UnreadableStateException("Malformed workflows JSON", e);
        }
    }

    private static DeploymentConfig toDeployment(JsonObject object) {
        DeploymentConfig deployment = new DeploymentConfig();
        deployment.setStrategy(toDeploymentStrategy(stringOrNull(object, "strategy")));
        JsonArray hosts = arrayOrNull(object, "hosts");
        if (hosts != null) {
            List<DeploymentHost> deploymentHosts = new ArrayList<>();
            for (JsonElement host : hosts) {
                deploymentHosts.add(toDeploymentHost(host.getAsJsonObject()));
            }
            deployment.setHosts(deploymentHosts.toArray(DeploymentHost[]::new));
        }
        return deployment;
    }

    private static DeploymentHost toDeploymentHost(JsonObject object) {
        DeploymentHost host = new DeploymentHost();
        host.setName(stringOrNull(object, "name"));
        host.setPriority(intOrZero(object, "priority"));
        return host;
    }

    /**
     * Like the HTTP path, ignores a strategy this version of the Cloud API does not know.
     */
    private static @Nullable DeploymentStrategy toDeploymentStrategy(@Nullable String strategy) {
        if (strategy == null) {
            return null;
        }
        try {
            return DeploymentStrategy.valueOf(strategy.toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException unknown) {
            return null;
        }
    }

    private static ScalingConfig toScaling(JsonObject object) {
        ScalingConfig scaling = new ScalingConfig();
        scaling.setAvailableSlots(intOrZero(object, "available_slots"));
        scaling.setMaxServers(intOrZero(object, "max_servers"));
        scaling.setMinServers(intOrZero(object, "min_servers"));
        if (isPresent(object, "player_threshold")) {
            scaling.setPlayerThreshold(object.get("player_threshold").getAsDouble());
        }
        scaling.setScalingMode(toScalingMode(stringOrNull(object, "scaling_mode")));
        if (isPresent(object, "scale_down")) {
            scaling.setScaleDown(toScaleDown(object.getAsJsonObject("scale_down")));
        }
        return scaling;
    }

    /**
     * The Controller's {@code SERVERS} mode is the Cloud API's {@link ScalingMode#PLAYERS}, as on the HTTP path.
     */
    private static @Nullable ScalingMode toScalingMode(@Nullable String scalingMode) {
        if (scalingMode == null) {
            return null;
        }
        return switch (scalingMode) {
            case "SLOTS" -> ScalingMode.SLOTS;
            case "SERVERS" -> ScalingMode.PLAYERS;
            default -> null;
        };
    }

    private static ScaleDownConfig toScaleDown(JsonObject object) {
        ScaleDownConfig scaleDown = new ScaleDownConfig();
        scaleDown.setIdleTime(stringOrNull(object, "idle_time"));
        if (isPresent(object, "ignore_players")) {
            scaleDown.setIgnorePlayers(object.get("ignore_players").getAsBoolean());
        }
        return scaleDown;
    }

    private static WorkflowsConfig toWorkflows(JsonObject object) {
        WorkflowsConfig workflows = new WorkflowsConfig();
        workflows.setManual(stringsOrNull(object, "manual"));
        if (isPresent(object, "when")) {
            JsonObject when = object.getAsJsonObject("when");
            WorkflowWhen workflowWhen = new WorkflowWhen();
            workflowWhen.setStart(stringsOrNull(when, "start"));
            workflowWhen.setStop(stringsOrNull(when, "stop"));
            workflows.setWhen(workflowWhen);
        }
        return workflows;
    }

    /**
     * Returns null for empty input and for the JSON value {@code null}.
     */
    private static @Nullable JsonObject parseObject(ByteString json) {
        if (json.isEmpty()) {
            return null;
        }
        JsonElement element = JsonParser.parseString(json.toStringUtf8());
        return element.isJsonNull() ? null : element.getAsJsonObject();
    }

    private static boolean isPresent(JsonObject object, String key) {
        return object.has(key) && !object.get(key).isJsonNull();
    }

    private static @Nullable String stringOrNull(JsonObject object, String key) {
        return isPresent(object, key) ? object.get(key).getAsString() : null;
    }

    private static int intOrZero(JsonObject object, String key) {
        return isPresent(object, key) ? object.get(key).getAsInt() : 0;
    }

    private static @Nullable JsonArray arrayOrNull(JsonObject object, String key) {
        return isPresent(object, key) ? object.getAsJsonArray(key) : null;
    }

    private static @Nullable List<String> stringsOrNull(JsonObject object, String key) {
        JsonArray array = arrayOrNull(object, key);
        if (array == null) {
            return null;
        }
        List<String> values = new ArrayList<>(array.size());
        for (JsonElement element : array) {
            values.add(element.isJsonNull() ? null : element.getAsString());
        }
        return values;
    }
}
