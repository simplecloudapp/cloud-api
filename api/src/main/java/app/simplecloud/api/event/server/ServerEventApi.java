package app.simplecloud.api.event.server;

import app.simplecloud.api.event.Subscription;

import java.util.function.Consumer;

/**
 * API for subscribing to server events.
 */
public interface ServerEventApi {

    /**
     * Subscribes to server start events.
     *
     * @param handler the callback to invoke when a server starts
     * @return a subscription that can be closed to stop receiving events
     */
    Subscription onStarted(Consumer<? super ServerStartedEvent> handler);

    /**
     * Subscribes to server stop events.
     *
     * @param handler the callback to invoke when a server stops
     * @return a subscription that can be closed to stop receiving events
     */
    Subscription onStopped(Consumer<? super ServerStoppedEvent> handler);

    /**
     * Subscribes to server state change events.
     *
     * @param handler the callback to invoke when a server's state changes
     * @return a subscription that can be closed to stop receiving events
     */
    Subscription onStateChanged(Consumer<? super ServerStateChangedEvent> handler);

    /**
     * Subscribes to server deletion events.
     *
     * @param handler the callback to invoke when a server is deleted
     * @return a subscription that can be closed to stop receiving events
     */
    Subscription onDeleted(Consumer<? super ServerDeletedEvent> handler);

    /**
     * Subscribes to server update events.
     *
     * @param handler the callback to invoke when a server is updated
     * @return a subscription that can be closed to stop receiving events
     */
    Subscription onUpdated(Consumer<? super ServerUpdatedEvent> handler);
}
