package app.simplecloud.api.event.persistentserver;

import app.simplecloud.api.persistentserver.PersistentServer;
import java.time.Instant;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;

/**
 * Event fired when a persistent server is deleted.
 */
public interface PersistentServerDeletedEvent {

    /**
     * Returns the network ID this event belongs to.
     *
     * @return the network ID
     */
    String getNetworkId();

    /**
     * Returns the ID of the deleted persistent server.
     *
     * @return the persistent server ID
     */
    String getPersistentServerId();

    /**
     * Returns the persistent server as this event describes it.
     *
     * @return the persistent server, or null if the controller didn't send it
     */
    @Nullable PersistentServer getPersistentServer();

    /**
     * Returns the name of the deleted persistent server.
     *
     * @return the persistent server name, or null if not available
     */
    @Nullable String getName();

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
