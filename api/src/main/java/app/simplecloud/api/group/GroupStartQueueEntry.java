package app.simplecloud.api.group;

import java.util.List;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;

/**
 * The requested server starts of one group in the {@link GroupStartQueue}.
 *
 * @param failedStarts the failed starts
 * @param queuedStarts the waiting starts
 * @param serverGroupId the id of the group
 * @param serverGroupName the name of the group
 * @param starts the single starts
 * @param totalStarts the waiting and failed starts
 */
public record GroupStartQueueEntry(
        int failedStarts,
        int queuedStarts,
        @Nullable String serverGroupId,
        @Nullable String serverGroupName,
        List<GroupStartQueueItem> starts,
        int totalStarts) {

    public GroupStartQueueEntry {
        starts = List.copyOf(starts);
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
     * @deprecated use {@link #queuedStarts()}; will be removed in 1.0.0
     */
    @Deprecated(forRemoval = true)
    @ApiStatus.ScheduledForRemoval(inVersion = "1.0.0")
    public int getQueuedStarts() {
        return queuedStarts;
    }

    /**
     * @deprecated use {@link #serverGroupId()}; will be removed in 1.0.0
     */
    @Deprecated(forRemoval = true)
    @ApiStatus.ScheduledForRemoval(inVersion = "1.0.0")
    @Nullable public String getServerGroupId() {
        return serverGroupId;
    }

    /**
     * @deprecated use {@link #serverGroupName()}; will be removed in 1.0.0
     */
    @Deprecated(forRemoval = true)
    @ApiStatus.ScheduledForRemoval(inVersion = "1.0.0")
    @Nullable public String getServerGroupName() {
        return serverGroupName;
    }

    /**
     * @deprecated use {@link #starts()}; will be removed in 1.0.0
     */
    @Deprecated(forRemoval = true)
    @ApiStatus.ScheduledForRemoval(inVersion = "1.0.0")
    public List<GroupStartQueueItem> getStarts() {
        return starts;
    }

    /**
     * @deprecated use {@link #totalStarts()}; will be removed in 1.0.0
     */
    @Deprecated(forRemoval = true)
    @ApiStatus.ScheduledForRemoval(inVersion = "1.0.0")
    public int getTotalStarts() {
        return totalStarts;
    }
}
