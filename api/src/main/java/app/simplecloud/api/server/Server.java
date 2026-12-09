package app.simplecloud.api.server;

import app.simplecloud.api.base.ServerBase;
import app.simplecloud.api.blueprint.Blueprint;
import app.simplecloud.api.group.Group;
import app.simplecloud.api.persistentserver.PersistentServer;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;

import java.time.Instant;
import java.util.Map;

/**
 * A server started by the controller, from a group or a persistent server.
 *
 * <p>Provides detailed information about a server's state, resource usage,
 * network configuration, and associated base configuration.
 *
 * <p>A server can be spawned from either a {@link Group} or a {@link PersistentServer}.
 * Use {@link #getServerBase()} to access common configuration properties regardless
 * of the source type, or use {@link #getGroup()} / {@link #getPersistentServer()} to
 * access type-specific properties.
 */
public interface Server {

    /**
     * Returns the unique identifier of this server.
     *
     * @return the server ID
     */
    String getServerId();

    /**
     * Returns the ID of the persistent server this server was started from.
     *
     * @return the persistent server ID, or null if spawned from a group
     */
    @Nullable String getPersistentServerId();

    /**
     * Returns the numerical ID of this server (typically a sequential number).
     *
     * @return the numerical ID
     */
    int getNumericalId();

    /**
     * Returns the ID of the group this server was started from.
     *
     * @return the server group ID, or null if spawned from a persistent server
     */
    @Nullable String getServerGroupId();

    /**
     * Returns the ID of the host machine running this server.
     *
     * @return the serverhost ID, or null if the server is not placed on a host yet
     */
    @Nullable String getServerhostId();

    /**
     * Returns the network ID this server belongs to.
     *
     * @return the network ID
     */
    String getNetworkId();

    /**
     * Returns the IP address where this server is accessible.
     *
     * @return the IP address, or null if not yet assigned
     */
    @Nullable String getIp();

    /**
     * Returns the port where this server is listening.
     *
     * @return the port number, or null if not yet assigned
     */
    @Nullable Integer getPort();

    /**
     * Returns the minimum memory allocation for this server (in MB).
     *
     * @return the minimum memory, or 0 if unknown
     */
    Integer getMinMemory();

    /**
     * Returns the maximum memory allocation for this server (in MB).
     *
     * @return the maximum memory, or 0 if unknown
     */
    Integer getMaxMemory();

    /**
     * Returns the current CPU usage as a percentage (0.0 to 100.0).
     *
     * @return the CPU usage percentage, or null if not available
     */
    @Nullable Double getCpuUsage();

    /**
     * Returns the current memory usage (in MB).
     *
     * @return the memory usage, or null if not available
     */
    @Nullable Double getMemoryUsage();

    /**
     * Returns the used Java heap (in MB), as the server reported it.
     *
     * @return the heap usage, or null if the server doesn't report it or its last report is older than two minutes
     */
    @Nullable Double getHeapUsage();

    /**
     * Returns the current number of connected players.
     *
     * @return the player count, or 0 if not available
     */
    Integer getPlayerCount();

    /**
     * Returns the maximum number of players allowed on this server.
     *
     * @return the max players, or 0 if unknown
     */
    Integer getMaxPlayers();

    /**
     * Returns the current lifecycle state of this server.
     *
     * @return the server state
     */
    ServerState getState();

    /**
     * @deprecated use {@link #createdAt()}; will be removed in 1.0.0
     */
    @Deprecated(forRemoval = true)
    @ApiStatus.ScheduledForRemoval(inVersion = "1.0.0")
    String getCreatedAt();

    /**
     * Returns the time when this server was created.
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
     * Returns the time when this server was last updated.
     *
     * @return the update time
     */
    default Instant updatedAt() {
        return Instant.parse(getUpdatedAt());
    }

    /**
     * @deprecated use {@link #lastActivity()}; will be removed in 1.0.0
     */
    @Deprecated(forRemoval = true)
    @ApiStatus.ScheduledForRemoval(inVersion = "1.0.0")
    @Nullable String getLastActivity();

    /**
     * Returns the time of the last activity on this server.
     *
     * @return the last activity time, or null if not available
     */
    default @Nullable Instant lastActivity() {
        String value = getLastActivity();
        return value == null ? null : Instant.parse(value);
    }

    /**
     * Returns custom properties attached to this server. Whole numbers are returned as {@link Long}, other numbers as {@link Double}.
     *
     * @return the properties map, or null if none set
     */
    @Nullable Map<String, Object> getProperties();

    /**
     * Returns the blueprint this server was created from.
     *
     * <p>For persistent servers the controller only sends the blueprint in events. For servers fetched through
     * {@code ServerApi} use {@code BlueprintApi.getBlueprintById} with the id from the persistent server source.
     *
     * @return the blueprint, or null if not available
     */
    @Nullable Blueprint getBlueprint();

    /**
     * Returns the server base configuration.
     *
     * <p>This returns the common configuration properties regardless of whether
     * this server was spawned from a group or a persistent server.
     *
     * @return the server base (either a Group or PersistentServer)
     */
    ServerBase getServerBase();

    /**
     * Returns the server group this server belongs to, if spawned from a group.
     *
     * @return the server group, or null if this server was spawned from a persistent server
     */
    @Nullable Group getGroup();

    /**
     * Returns the persistent server configuration, if spawned from a persistent server.
     *
     * @return the persistent server, or null if this server was spawned from a group
     */
    @Nullable PersistentServer getPersistentServer();

    /**
     * Returns whether this server was spawned from a group.
     *
     * @return true if spawned from a group, false if spawned from a persistent server
     */
    default boolean isFromGroup() {
        return getGroup() != null;
    }

    /**
     * Returns whether this server was spawned from a persistent server.
     *
     * @return true if spawned from a persistent server, false if spawned from a group
     */
    default boolean isFromPersistentServer() {
        return getPersistentServer() != null;
    }

    /**
     * Returns the server group this server belongs to.
     *
     * @return the server group
     * @throws IllegalStateException if this server was spawned from a persistent server
     * @deprecated Use {@link #getGroup()} instead. This method throws if the server
     *             was spawned from a persistent server. Will be removed in 1.0.0.
     */
    @Deprecated(forRemoval = true)
    @ApiStatus.ScheduledForRemoval(inVersion = "1.0.0")
    default Group getServerGroup() {
        Group group = getGroup();
        if (group == null) {
            throw new IllegalStateException(
                    "Server was spawned from a persistent server, not a group. Use getGroup() or getPersistentServer() instead.");
        }
        return group;
    }
}
