package app.simplecloud.api.persistentserver;

import app.simplecloud.api.base.ServerBase;
import org.jetbrains.annotations.Nullable;

/**
 * A single server that the controller keeps running while it is active, and stops when it is not. Unlike a
 * group, it doesn't scale.
 */
public interface PersistentServer extends ServerBase {

    /**
     * Returns the unique identifier of this persistent server.
     *
     * @return the persistent server ID
     */
    String getPersistentServerId();

    /**
     * Returns whether this persistent server is active.
     *
     * <p>The controller starts an active persistent server when it isn't running, and stops an inactive one.
     *
     * @return true if active, false otherwise, or null if not set
     */
    @Nullable Boolean isActive();

    /**
     * Returns the priority of this persistent server.
     *
     * @return the priority, or null if not set
     */
    @Nullable Integer getPriority();

    /**
     * Returns the player count of the running server, or {@code 0} if it isn't running.
     *
     * @return current player count
     */
    int getPlayerCount();

    /**
     * Returns the ID of the serverhost this persistent server is assigned to.
     *
     * @return the serverhost ID, or null if not set
     */
    @Nullable String getServerhostId();
}
