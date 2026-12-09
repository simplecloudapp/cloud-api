package app.simplecloud.api.group;

import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * The server starts requested with {@link GroupApi#requestServerStart(String)} that are still waiting or failed,
 * for all groups. The controller gives up on a start after 5 minutes without a serverhost with room. Failed
 * starts stay in the queue for a while, so you can see why they failed.
 *
 * @param count the number of groups in {@link #items()}
 * @param failedStarts the failed starts of all groups
 * @param items one entry per group, the groups with the most waiting starts first
 * @param queuedStarts the waiting starts of all groups
 * @param totalStarts the waiting and failed starts of all groups
 */
public record GroupStartQueue(
        int count, int failedStarts, List<GroupStartQueueEntry> items, int queuedStarts, int totalStarts) {

    public GroupStartQueue {
        items = List.copyOf(items);
    }

    /**
     * @deprecated use {@link #count()}; will be removed in 1.0.0
     */
    @Deprecated(forRemoval = true)
    @ApiStatus.ScheduledForRemoval(inVersion = "1.0.0")
    public int getCount() {
        return count;
    }

    /**
     * @deprecated use {@link #failedStarts()}; will be removed in 1.0.0
     */
    @Deprecated(forRemoval = true)
    @ApiStatus.ScheduledForRemoval(inVersion = "1.0.0")
    public int getFailedStarts() {
        return failedStarts;
    }

    /**
     * @deprecated use {@link #items()}; will be removed in 1.0.0
     */
    @Deprecated(forRemoval = true)
    @ApiStatus.ScheduledForRemoval(inVersion = "1.0.0")
    public List<GroupStartQueueEntry> getItems() {
        return items;
    }

    /**
     * @deprecated use {@link #queuedStarts()}; will be removed in 1.0.0
     */
    @Deprecated(forRemoval = true)
    @ApiStatus.ScheduledForRemoval(inVersion = "1.0.0")
    public int getQueuedStarts() {
        return queuedStarts;
    }

    /**
     * @deprecated use {@link #totalStarts()}; will be removed in 1.0.0
     */
    @Deprecated(forRemoval = true)
    @ApiStatus.ScheduledForRemoval(inVersion = "1.0.0")
    public int getTotalStarts() {
        return totalStarts;
    }

    /**
     * Returns the entry of a group.
     *
     * @param serverGroupId the id of the group
     * @return the entry, or null if the group has no starts in the queue
     */
    public @Nullable GroupStartQueueEntry findByServerGroupId(String serverGroupId) {
        for (GroupStartQueueEntry item : items) {
            if (serverGroupId.equals(item.serverGroupId())) {
                return item;
            }
        }
        return null;
    }

    /**
     * Returns the entry of a group.
     *
     * @param serverGroupName the name of the group
     * @return the entry, or null if the group has no starts in the queue
     */
    public @Nullable GroupStartQueueEntry findByServerGroupName(String serverGroupName) {
        for (GroupStartQueueEntry item : items) {
            if (serverGroupName.equals(item.serverGroupName())) {
                return item;
            }
        }
        return null;
    }
}
