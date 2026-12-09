package app.simplecloud.api.event.group;

import app.simplecloud.api.event.CloudEvent;
import app.simplecloud.api.group.Group;

/**
 * Event fired when a server group is updated.
 */
public interface GroupUpdatedEvent extends CloudEvent {

    /**
     * Returns the ID of the updated server group.
     *
     * @return the server group ID
     */
    String getServerGroupId();

    /**
     * Returns the updated server group.
     *
     * @return the group
     * @throws IllegalStateException if group data is not available
     */
    Group getGroup();
}
