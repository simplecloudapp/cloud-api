package app.simplecloud.api.event.group;

import app.simplecloud.api.group.Group;
import java.time.Instant;
import org.jetbrains.annotations.ApiStatus;

/**
 * Event fired when a server group is created.
 */
public interface GroupCreatedEvent {

    /**
     * Returns the network ID this event belongs to.
     *
     * @return the network ID
     */
    String getNetworkId();

    /**
     * Returns the ID of the created server group.
     *
     * @return the server group ID
     */
    String getServerGroupId();

    /**
     * Returns the created server group.
     *
     * @return the group
     * @throws IllegalStateException if group data is not available
     */
    Group getGroup();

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
