package app.simplecloud.api.event.blueprint;

import app.simplecloud.api.blueprint.Blueprint;
import java.time.Instant;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;

/**
 * Event fired when a blueprint is deleted.
 */
public interface BlueprintDeletedEvent {

    /**
     * Returns the network ID this event belongs to.
     *
     * @return the network ID
     */
    String getNetworkId();

    /**
     * Returns the ID of the deleted blueprint.
     *
     * @return the blueprint ID
     */
    String getBlueprintId();

    /**
     * Returns the name of the deleted blueprint.
     *
     * @return the blueprint name, or null if not available
     */
    @Nullable String getName();

    /**
     * Returns the blueprint as it was before deletion.
     *
     * @return the blueprint, or null if the controller did not send it
     */
    @Nullable Blueprint getBlueprint();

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
