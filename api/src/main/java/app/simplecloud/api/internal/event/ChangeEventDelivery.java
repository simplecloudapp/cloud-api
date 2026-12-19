package app.simplecloud.api.internal.event;

import app.simplecloud.api.internal.networkcopy.NetworkCopySynchronizer;
import app.simplecloud.api.internal.networkcopy.RevisionHeaders;
import io.nats.client.Message;

import java.util.function.Consumer;

/**
 * Hands events about servers, groups and persistent servers to plugin handlers once the network copy shows their
 * change, so that a handler that reads sees at least that change. The wait blocks only the dispatcher of the
 * subscription, so events keep their order and the network copy keeps receiving state messages.
 */
public final class ChangeEventDelivery {

    private final NetworkCopySynchronizer networkCopySynchronizer;

    public ChangeEventDelivery(NetworkCopySynchronizer networkCopySynchronizer) {
        this.networkCopySynchronizer = networkCopySynchronizer;
    }

    /**
     * Skips the handler if the plugin unsubscribed while the event waited.
     */
    public <E> void deliver(Message message, E event, Consumer<E> handler) {
        networkCopySynchronizer.awaitEvent(RevisionHeaders.read(message));
        if (message.getSubscription().isActive()) {
            handler.accept(event);
        }
    }
}
