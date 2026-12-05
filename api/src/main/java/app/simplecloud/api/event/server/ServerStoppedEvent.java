package app.simplecloud.api.event.server;

import app.simplecloud.api.server.Server;
import java.time.Instant;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;

/**
 * Event fired when a server stops.
 */
public interface ServerStoppedEvent {

    /**
     * Returns the network ID this event belongs to.
     *
     * @return the network ID
     */
    String getNetworkId();

    /**
     * Returns the ID of the stopped server.
     *
     * @return the server ID
     */
    String getServerId();

    /**
     * Returns the server group ID this server belongs to.
     *
     * @return the server group ID, or null if the server belongs to a persistent server
     */
    @Nullable String getServerGroupId();

    /**
     * Returns the stopped server.
     *
     * @return the server
     * @throws IllegalStateException if server data is not available
     */
    Server getServer();

    /**
     * Returns whether the server crashed (stopped unexpectedly).
     *
     * @return true if the server crashed, false if it stopped normally
     */
    boolean isCrashed();

    /**
     * Returns whether the server crashed (stopped unexpectedly).
     *
     * @return true if the server crashed, false if it stopped normally
     * @deprecated use {@link #isCrashed()}; will be removed in 1.0.0
     */
    @Deprecated(forRemoval = true)
    @ApiStatus.ScheduledForRemoval(inVersion = "1.0.0")
    default boolean getCrashed() {
        return isCrashed();
    }

    /**
     * Returns the exit code of the server process.
     *
     * @return the exit code, or null if not available
     */
    @Nullable Integer getExitCode();

    /**
     * Returns the reason why the server stopped.
     *
     * @return the stop reason, or null if not available
     */
    @Nullable String getReason();

    /**
     * @deprecated use {@link #timestamp()}; will be removed in 1.0.0
     */
    @Deprecated(forRemoval = true)
    @ApiStatus.ScheduledForRemoval(inVersion = "1.0.0")
    String getTimestamp();

    /**
     * Returns the time when this event occurred.
     *
     * @return the time
     */
    default Instant timestamp() {
        return Instant.parse(getTimestamp());
    }
}
