package app.simplecloud.api.blueprint;

import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;

import java.time.Instant;
import java.util.List;

/**
 * The software a server is set up with: server software, Minecraft version, runtime and the workflow steps that
 * prepare the server files. Groups and persistent servers use it through their {@link
 * app.simplecloud.api.group.SourceConfig}.
 */
public interface Blueprint {

    /**
     * Returns the unique identifier of this blueprint.
     *
     * @return the blueprint ID
     */
    String getBlueprintId();

    /**
     * Returns the human-readable name of this blueprint.
     *
     * @return the blueprint name
     */
    String getName();

    /**
     * Returns the configurator used to set up this blueprint.
     *
     * @return the configurator name, or null if not set
     */
    @Nullable String getConfigurator();

    /**
     * Returns the Minecraft version this blueprint is configured for.
     *
     * @return the Minecraft version, or null if not applicable
     */
    @Nullable String getMinecraftVersion();

    /**
     * Returns the server software type (e.g., "paper", "spigot", "velocity").
     *
     * @return the server software, or null if not set
     */
    @Nullable String getServerSoftware();

    /**
     * Returns the download URL for the server software.
     *
     * @return the server URL, or null if not set
     */
    @Nullable String getServerUrl();

    /**
     * Returns the specific version of the server software.
     *
     * @return the software version, or null if not set
     */
    @Nullable String getSoftwareVersion();

    /**
     * Returns the runtime configuration for servers using this blueprint.
     *
     * <p>Defines the runtime type (Java or binary) and associated configuration. In blueprints from events,
     * numbers and booleans in {@code with} are strings, lists and objects are decoded.
     *
     * @return the runtime config, or null if not set
     */
    @Nullable RuntimeConfig getRuntimeConfig();

    /**
     * Returns the workflow steps to execute during server lifecycle events.
     *
     * @return the list of workflow step IDs, or null if none defined
     */
    @Nullable List<String> getWorkflowSteps();

    /**
     * @deprecated use {@link #createdAt()}; will be removed in 1.0.0
     */
    @Deprecated(forRemoval = true)
    @ApiStatus.ScheduledForRemoval(inVersion = "1.0.0")
    @Nullable String getCreatedAt();

    /**
     * Returns the time when this blueprint was created.
     *
     * @return the creation time, or null if not available, for example in update events
     */
    default @Nullable Instant createdAt() {
        String value = getCreatedAt();
        return value == null ? null : Instant.parse(value);
    }

    /**
     * @deprecated use {@link #updatedAt()}; will be removed in 1.0.0
     */
    @Deprecated(forRemoval = true)
    @ApiStatus.ScheduledForRemoval(inVersion = "1.0.0")
    @Nullable String getUpdatedAt();

    /**
     * Returns the time when this blueprint was last updated.
     *
     * @return the update time, or null if not available
     */
    default @Nullable Instant updatedAt() {
        String value = getUpdatedAt();
        return value == null ? null : Instant.parse(value);
    }
}
