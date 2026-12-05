package app.simplecloud.api.event.blueprint;

import app.simplecloud.api.blueprint.Blueprint;
import app.simplecloud.api.event.CloudEvent;
import org.jetbrains.annotations.Nullable;

/**
 * Event fired when a blueprint is deleted.
 */
public interface BlueprintDeletedEvent extends CloudEvent {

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
}
