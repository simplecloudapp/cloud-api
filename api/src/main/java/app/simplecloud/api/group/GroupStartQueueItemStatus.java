package app.simplecloud.api.group;

import org.jetbrains.annotations.Nullable;

import java.util.Locale;

/**
 * The status of a {@link GroupStartQueueItem}.
 */
public enum GroupStartQueueItemStatus {
    /**
     * The start waits for a serverhost with room.
     */
    PENDING,
    /**
     * The controller gave up on the start. See {@link GroupStartQueueItem#failureReason()}.
     */
    FAILED,
    /**
     * The controller sent a status this API version doesn't know.
     */
    UNKNOWN;

    /**
     * Parses a status sent by the controller, ignoring case.
     *
     * @param value the status, such as {@code pending}
     * @return the status, or {@link #UNKNOWN} if it is null, blank or unknown
     */
    public static GroupStartQueueItemStatus fromApiValue(@Nullable String value) {
        if (value == null || value.isBlank()) {
            return UNKNOWN;
        }
        return switch (value.toLowerCase(Locale.ROOT)) {
            case "pending" -> PENDING;
            case "failed" -> FAILED;
            default -> UNKNOWN;
        };
    }
}
