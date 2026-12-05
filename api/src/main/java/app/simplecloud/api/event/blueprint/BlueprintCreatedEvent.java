package app.simplecloud.api.event.blueprint;

import app.simplecloud.api.blueprint.Blueprint;
import app.simplecloud.api.event.CloudEvent;

/**
 * Event fired when a blueprint is created.
 */
public interface BlueprintCreatedEvent extends CloudEvent {

    /**
     * Returns the ID of the created blueprint.
     *
     * @return the blueprint ID
     */
    String getBlueprintId();

    /**
     * Returns the created blueprint.
     *
     * @return the blueprint
     * @throws IllegalStateException if blueprint data is not available
     */
    Blueprint getBlueprint();
}
