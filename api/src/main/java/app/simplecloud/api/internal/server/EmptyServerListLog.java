package app.simplecloud.api.internal.server;

import app.simplecloud.api.CloudApiOptions;
import app.simplecloud.api.runtime.SimpleCloudRuntime;

import java.util.Locale;
import java.util.Objects;
import java.util.logging.Logger;

/** Warns about empty server lists while {@code SIMPLECLOUD_CLOUD_API_DEBUG} is on. */
final class EmptyServerListLog {

    private static final Logger LOGGER = Logger.getLogger(EmptyServerListLog.class.getName());

    private final CloudApiOptions options;

    EmptyServerListLog(CloudApiOptions options) {
        this.options = options;
    }

    void warnIfEnabled(ServerListRequest request) {
        if (!isEnabled()) {
            return;
        }
        LOGGER.warning(() -> "getAllServers returned an empty result"
                + " [runtimeServer=" + SimpleCloudRuntime.serverName()
                + ", uniqueId=" + SimpleCloudRuntime.serverId()
                + ", group=" + SimpleCloudRuntime.groupName()
                + ", numericalId=" + SimpleCloudRuntime.numericalId()
                + ", component=" + (options.getComponent() == null ? "" : options.getComponent())
                + ", controllerUrl=" + options.getControllerUrl()
                + ", request=" + request
                + "]");
    }

    private static boolean isEnabled() {
        String debug = Objects.requireNonNullElse(System.getenv("SIMPLECLOUD_CLOUD_API_DEBUG"), "");
        return switch (debug.trim().toLowerCase(Locale.ROOT)) {
            case "true", "1", "yes", "on" -> true;
            default -> false;
        };
    }
}
