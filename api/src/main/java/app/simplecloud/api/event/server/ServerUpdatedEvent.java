package app.simplecloud.api.event.server;

import app.simplecloud.api.server.Server;
import java.time.Instant;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;

/**
 * Event fired when a server is updated.
 */
public interface ServerUpdatedEvent {

    /**
     * Returns the network ID this event belongs to.
     *
     * @return the network ID
     */
    String getNetworkId();

    /**
     * Returns the ID of the updated server.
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
     * Returns the updated server.
     *
     * @return the server
     * @throws IllegalStateException if server data is not available
     */
    Server getServer();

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
