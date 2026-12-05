package app.simplecloud.api.runtime;

/**
 * Reads which server this process is, from the environment variables the serverhost sets when it starts a server.
 */
public final class SimpleCloudRuntime {

    private SimpleCloudRuntime() {}

    /**
     * Returns the server ID from {@code SIMPLECLOUD_UNIQUE_ID}.
     *
     * @return the server ID, or an empty string if not set
     */
    public static String serverId() {
        return value("SIMPLECLOUD_UNIQUE_ID");
    }

    /**
     * Returns the group name from {@code SIMPLECLOUD_GROUP}. For a persistent server this is its name.
     *
     * @return the group name, or an empty string if not set
     */
    public static String groupName() {
        return value("SIMPLECLOUD_GROUP");
    }

    /**
     * Returns the numerical ID from {@code SIMPLECLOUD_NUMERICAL_ID}.
     *
     * @return the numerical ID, or an empty string if not set
     */
    public static String numericalId() {
        return value("SIMPLECLOUD_NUMERICAL_ID");
    }

    /**
     * Returns the cloud name of this server, such as {@code lobby-1}.
     *
     * @return the group name and numerical ID joined with a dash, the group name if there is no numerical ID,
     *     or the server ID if there is no group name
     */
    public static String serverName() {
        String groupName = groupName();
        String numericalId = numericalId();

        if (!groupName.isBlank() && !numericalId.isBlank()) {
            return groupName + "-" + numericalId;
        }
        if (!groupName.isBlank()) {
            return groupName;
        }
        return serverId();
    }

    private static String value(String key) {
        String value = System.getenv(key);
        return value == null ? "" : value.trim();
    }
}
