package app.simplecloud.api.event.group;

import app.simplecloud.api.group.Group;

/**
 * Event fired when a server group is updated.
 */
public interface GroupUpdatedEvent {

    /**
     * Returns the network ID this event belongs to.
     *
     * @return the network ID
     */
    String getNetworkId();

    /**
     * Returns the ID of the updated server group.
     *
     * @return the server group ID
     */
    String getServerGroupId();

    /**
     * Always throws. Look the group up with
     * {@link app.simplecloud.api.group.GroupApi#getGroupById(String)} and {@link #getServerGroupId()}.
     *
     * <p>The lookup can still return the group cached before the update. To avoid that, call
     * {@code api.cache().invalidateByType(EntityType.GROUP)} first.
     *
     * @return never returns
     * @throws IllegalStateException always
     */
    Group getGroup();

    /**
     * Returns the timestamp when this event occurred (ISO 8601 format).
     *
     * @return the timestamp
     */
    String getTimestamp();
}

