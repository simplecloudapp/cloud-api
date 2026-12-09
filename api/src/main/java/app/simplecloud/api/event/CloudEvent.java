package app.simplecloud.api.event;

import org.jetbrains.annotations.ApiStatus;

import java.time.Instant;

/**
 * Base type of all events the controller publishes.
 */
public interface CloudEvent {

    /**
     * Returns the network ID this event belongs to.
     *
     * @return the network ID
     */
    String getNetworkId();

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
