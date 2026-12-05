package app.simplecloud.api.event.blueprint;

import app.simplecloud.api.blueprint.Blueprint;
import java.time.Instant;
import org.jetbrains.annotations.ApiStatus;

/**
 * Event fired when a blueprint is updated.
 */
public interface BlueprintUpdatedEvent {

    /**
     * Returns the network ID this event belongs to.
     *
     * @return the network ID
     */
    String getNetworkId();

    /**
     * Returns the ID of the updated blueprint.
     *
     * @return the blueprint ID
     */
    String getBlueprintId();

    /**
     * Returns the updated blueprint.
     *
     * @return the blueprint
     * @throws IllegalStateException if blueprint data is not available
     */
    Blueprint getBlueprint();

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
