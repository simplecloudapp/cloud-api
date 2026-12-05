package app.simplecloud.api.event.group;

import app.simplecloud.api.group.Group;
import java.time.Instant;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;

/**
 * Event fired when a server group is deleted.
 */
public interface GroupDeletedEvent {

    /**
     * Returns the network ID this event belongs to.
     *
     * @return the network ID
     */
    String getNetworkId();

    /**
     * Returns the ID of the deleted server group.
     *
     * @return the server group ID
     */
    String getServerGroupId();

    /**
     * Returns the name of the deleted server group.
     *
     * @return the group name, or null if not available
     */
    @Nullable String getName();

    /**
     * Returns the server group as it was before it was deleted.
     *
     * @return the group, or null if the controller didn't send it
     */
    @Nullable Group getGroup();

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
