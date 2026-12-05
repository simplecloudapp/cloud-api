package app.simplecloud.api.event.persistentserver;

import app.simplecloud.api.event.CloudEvent;
import app.simplecloud.api.persistentserver.PersistentServer;
import org.jetbrains.annotations.Nullable;

/**
 * Event fired when a persistent server stops.
 */
public interface PersistentServerStoppedEvent extends CloudEvent {

    /**
     * Returns the ID of the stopped persistent server.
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
     * Returns why the server stopped.
     *
     * @return the reason, or null if none was given
     */
    @Nullable String getReason();

    /**
     * Returns whether the server process crashed.
     *
     * @return true if it crashed
     */
    boolean isCrashed();

    /**
     * Returns the exit code of the server process.
     *
     * @return the exit code, or null if not available
     */
    @Nullable Integer getExitCode();

    /**
     * Returns the ID of the server.
     *
     * @return the server ID, or null if not available
     */
    @Nullable String getServerId();
}
