package app.simplecloud.api.group;

import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;

/**
 * One requested server start.
 *
 * @param createdAt when the start was requested, as an RFC 3339 timestamp
 * @param failureReason why the start failed, such as {@code no capacity: group is at maximum servers}, or null
 *     while it is waiting
 * @param id the id of the start
 * @param status whether the start is waiting or failed
 */
public record GroupStartQueueItem(
        @Nullable String createdAt,
        @Nullable String failureReason,
        @Nullable String id,
        GroupStartQueueItemStatus status) {

    /**
     * @deprecated use {@link #createdAt()}; will be removed in 1.0.0
     */
    @Deprecated(forRemoval = true)
    @ApiStatus.ScheduledForRemoval(inVersion = "1.0.0")
    @Nullable public String getCreatedAt() {
        return createdAt;
    }

    /**
     * @deprecated use {@link #failureReason()}; will be removed in 1.0.0
     */
    @Deprecated(forRemoval = true)
    @ApiStatus.ScheduledForRemoval(inVersion = "1.0.0")
    @Nullable public String getFailureReason() {
        return failureReason;
    }

    /**
     * @deprecated use {@link #id()}; will be removed in 1.0.0
     */
    @Deprecated(forRemoval = true)
    @ApiStatus.ScheduledForRemoval(inVersion = "1.0.0")
    @Nullable public String getId() {
        return id;
    }

    /**
     * @deprecated use {@link #status()}; will be removed in 1.0.0
     */
    @Deprecated(forRemoval = true)
    @ApiStatus.ScheduledForRemoval(inVersion = "1.0.0")
    public GroupStartQueueItemStatus getStatus() {
        return status;
    }
}
