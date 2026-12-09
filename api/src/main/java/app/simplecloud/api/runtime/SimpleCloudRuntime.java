package app.simplecloud.api.runtime;

import org.jetbrains.annotations.ApiStatus;

import java.util.Optional;
import java.util.OptionalInt;

/**
 * Reads which server this process is, from the environment variables the serverhost sets when it starts a server.
 */
public final class SimpleCloudRuntime {

    private SimpleCloudRuntime() {}

    /**
     * Returns the server ID from {@code SIMPLECLOUD_UNIQUE_ID}.
     *
     * @return the server ID, or empty if not set
     */
    public static Optional<String> findServerId() {
        return value("SIMPLECLOUD_UNIQUE_ID");
    }

    /**
     * Returns the group name from {@code SIMPLECLOUD_GROUP}. For a persistent server this is its name.
     *
     * @return the group name, or empty if not set
     */
    public static Optional<String> findGroupName() {
        return value("SIMPLECLOUD_GROUP");
    }

    /**
     * Returns the numerical ID from {@code SIMPLECLOUD_NUMERICAL_ID}.
     *
     * @return the numerical ID, or empty if not set, not a number or negative, as for a persistent server
     */
    public static OptionalInt findNumericalId() {
        Optional<String> numericalId = value("SIMPLECLOUD_NUMERICAL_ID");
        if (numericalId.isEmpty()) {
            return OptionalInt.empty();
        }
        try {
            int parsed = Integer.parseInt(numericalId.get());
            return parsed < 0 ? OptionalInt.empty() : OptionalInt.of(parsed);
        } catch (NumberFormatException ignored) {
            return OptionalInt.empty();
        }
    }

    /**
     * Returns the cloud name of this server, such as {@code lobby-1}, or the name of a persistent server.
     *
     * @return the group name and numerical ID joined with a dash, the group name if there is no numerical ID,
     *     the server ID if there is no group name, or empty if none of them is set
     */
    public static Optional<String> findServerName() {
        Optional<String> groupName = findGroupName();
        if (groupName.isEmpty()) {
            return findServerId();
        }
        OptionalInt numericalId = findNumericalId();
        if (numericalId.isEmpty()) {
            return groupName;
        }
        return Optional.of(groupName.get() + "-" + numericalId.getAsInt());
    }

    /**
     * @deprecated use {@link #findServerId()}; will be removed in 1.0.0
     */
    @Deprecated(forRemoval = true)
    @ApiStatus.ScheduledForRemoval(inVersion = "1.0.0")
    public static String serverId() {
        return findServerId().orElse("");
    }

    /**
     * @deprecated use {@link #findGroupName()}; will be removed in 1.0.0
     */
    @Deprecated(forRemoval = true)
    @ApiStatus.ScheduledForRemoval(inVersion = "1.0.0")
    public static String groupName() {
        return findGroupName().orElse("");
    }

    /**
     * @deprecated use {@link #findNumericalId()}; will be removed in 1.0.0
     */
    @Deprecated(forRemoval = true)
    @ApiStatus.ScheduledForRemoval(inVersion = "1.0.0")
    public static String numericalId() {
        return value("SIMPLECLOUD_NUMERICAL_ID").orElse("");
    }

    /**
     * @deprecated use {@link #findServerName()}; will be removed in 1.0.0
     */
    @Deprecated(forRemoval = true)
    @ApiStatus.ScheduledForRemoval(inVersion = "1.0.0")
    public static String serverName() {
        return findServerName().orElse("");
    }

    private static Optional<String> value(String key) {
        return Optional.ofNullable(System.getenv(key)).map(String::trim).filter(value -> !value.isEmpty());
    }
}
