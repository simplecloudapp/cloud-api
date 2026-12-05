package app.simplecloud.api.group;

import java.time.Instant;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;

/**
 * One requested server start.
 *
 * @param createdAt when the start was requested
 * @param failureReason why the start failed, such as {@code no capacity: group is at maximum servers}, or null
 *     while it is waiting
 * @param id the id of the start
 * @param status whether the start is waiting or failed
 */
public record GroupStartQueueItem(
        @Nullable Instant createdAt,
        @Nullable String failureReason,
        @Nullable String id,
        GroupStartQueueItemStatus status) {

    /**
     * @deprecated use {@link #createdAt()}; will be removed in 1.0.0
     */
    @Deprecated(forRemoval = true)
    @ApiStatus.ScheduledForRemoval(inVersion = "1.0.0")
    @Nullable public String getCreatedAt() {
        return createdAt == null ? null : createdAt.toString();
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
