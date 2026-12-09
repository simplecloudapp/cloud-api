package app.simplecloud.api.base;

import app.simplecloud.api.group.GroupServerType;
import app.simplecloud.api.group.SourceConfig;
import app.simplecloud.api.group.WorkflowsConfig;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;

import java.time.Instant;
import java.util.List;
import java.util.Map;

/**
 * The settings that {@link app.simplecloud.api.group.Group} and
 * {@link app.simplecloud.api.persistentserver.PersistentServer} share. Every server is started from one of
 * them.
 */
public interface ServerBase {

    /**
     * Returns the name of this server configuration.
     *
     * @return the name
     */
    String getName();

    /**
     * Returns the minimum memory allocation (in MB).
     *
     * @return the minimum memory, or null if not set
     */
    @Nullable Integer getMinMemory();

    /**
     * Returns the maximum memory allocation (in MB).
     *
     * @return the maximum memory, or null if not set
     */
    @Nullable Integer getMaxMemory();

    /**
     * Returns the maximum number of players.
     *
     * @return the max players, or null if not set
     */
    @Nullable Integer getMaxPlayers();

    /**
     * Returns the source configuration.
     *
     * @return the source config, or null if not set
     */
    @Nullable SourceConfig getSource();

    /**
     * Returns the workflows configuration.
     *
     * @return the workflows config, or null if not set
     */
    @Nullable WorkflowsConfig getWorkflows();

    /**
     * Returns custom properties. Whole numbers are returned as {@link Long}, other numbers as {@link Double}.
     *
     * @return the properties map, or null if none set
     */
    @Nullable Map<String, Object> getProperties();

    /**
     * Returns tags for organization and filtering.
     *
     * @return the list of tags, or null if none set
     */
    @Nullable List<String> getTags();

    /**
     * Returns the type (SERVER or PROXY).
     *
     * @return the server type, or {@link GroupServerType#UNKNOWN_SERVER} if this version doesn't know it
     */
    GroupServerType getType();

    /**
     * @deprecated use {@link #createdAt()}; will be removed in 1.0.0
     */
    @Deprecated(forRemoval = true)
    @ApiStatus.ScheduledForRemoval(inVersion = "1.0.0")
    String getCreatedAt();

    /**
     * Returns the time when this was created.
     *
     * @return the creation time
     */
    default Instant createdAt() {
        return Instant.parse(getCreatedAt());
    }

    /**
     * @deprecated use {@link #updatedAt()}; will be removed in 1.0.0
     */
    @Deprecated(forRemoval = true)
    @ApiStatus.ScheduledForRemoval(inVersion = "1.0.0")
    String getUpdatedAt();

    /**
     * Returns the time when this was last updated.
     *
     * @return the update time
     */
    default Instant updatedAt() {
        return Instant.parse(getUpdatedAt());
    }

    /**
     * Returns whether this is a group configuration.
     *
     * @return true if this is a group, false if it's a persistent server
     */
    default boolean isGroup() {
        return this instanceof app.simplecloud.api.group.Group;
    }

    /**
     * Returns whether this is a persistent server configuration.
     *
     * @return true if this is a persistent server, false if it's a group
     */
    default boolean isPersistentServer() {
        return this instanceof app.simplecloud.api.persistentserver.PersistentServer;
    }
}
