package app.simplecloud.api.event.persistentserver;

import app.simplecloud.api.event.CloudEvent;
import app.simplecloud.api.persistentserver.PersistentServer;
import org.jetbrains.annotations.Nullable;

/**
 * Event fired when a persistent server is deleted.
 */
public interface PersistentServerDeletedEvent extends CloudEvent {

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
}
