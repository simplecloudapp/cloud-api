package app.simplecloud.api.base;

import app.simplecloud.api.group.GroupServerType;
import app.simplecloud.api.group.SourceConfig;
import app.simplecloud.api.group.WorkflowsConfig;
import java.util.List;
import java.util.Map;
import org.jetbrains.annotations.Nullable;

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
     * Returns the timestamp when this was created (ISO 8601 format).
     *
     * @return the creation timestamp
     */
    String getCreatedAt();

    /**
     * Returns the timestamp when this was last updated (ISO 8601 format).
     *
     * @return the update timestamp
     */
    String getUpdatedAt();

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
