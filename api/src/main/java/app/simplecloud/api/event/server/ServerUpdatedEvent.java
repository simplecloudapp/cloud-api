package app.simplecloud.api.event.server;

import app.simplecloud.api.event.CloudEvent;
import app.simplecloud.api.server.Server;
import org.jetbrains.annotations.Nullable;

/**
 * Event fired when a server is updated.
 */
public interface ServerUpdatedEvent extends CloudEvent {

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
}
