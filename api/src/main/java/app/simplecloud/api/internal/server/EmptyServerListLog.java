package app.simplecloud.api.internal.server;

import app.simplecloud.api.CloudApiOptions;

import java.util.Locale;
import java.util.logging.Logger;

/** Warns about empty server lists while {@code SIMPLECLOUD_CLOUD_API_DEBUG} is on. */
final class EmptyServerListLog {

    private static final Logger LOGGER = Logger.getLogger(ServerApiImpl.class.getName());

    private final CloudApiOptions options;

    EmptyServerListLog(CloudApiOptions options) {
        this.options = options;
    }

    void warnIfEnabled(ServerListRequest request) {
        if (!isEnabled()) {
            return;
        }
        LOGGER.warning(() -> "getAllServers returned an empty result"
                + " [runtimeServer=" + runtimeServerName()
                + ", uniqueId=" + envValue("SIMPLECLOUD_UNIQUE_ID")
                + ", group=" + envValue("SIMPLECLOUD_GROUP")
                + ", numericalId=" + envValue("SIMPLECLOUD_NUMERICAL_ID")
                + ", component=" + (options.getComponent() == null ? "" : options.getComponent())
                + ", controllerUrl=" + options.getControllerUrl()
                + ", request=" + request
                + "]");
    }

    private static boolean isEnabled() {
        return switch (envValue("SIMPLECLOUD_CLOUD_API_DEBUG").toLowerCase(Locale.ROOT)) {
            case "true", "1", "yes", "on" -> true;
            default -> false;
        };
    }

    private static String runtimeServerName() {
        String groupName = envValue("SIMPLECLOUD_GROUP");
        String numericalId = envValue("SIMPLECLOUD_NUMERICAL_ID");
        if (!groupName.isBlank() && !numericalId.isBlank()) {
            return groupName + "-" + numericalId;
        }
        if (!groupName.isBlank()) {
            return groupName;
        }
        return envValue("SIMPLECLOUD_UNIQUE_ID");
    }

    private static String envValue(String key) {
        String value = System.getenv(key);
        return value == null ? "" : value.trim();
    }
}
