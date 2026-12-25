package app.simplecloud.api.internal.event;

import app.simplecloud.api.event.Subscription;
import app.simplecloud.api.internal.nats.NatsClient;
import app.simplecloud.api.internal.nats.NatsDispatcher;
import app.simplecloud.api.internal.networkcopy.NetworkCopy;

import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Subscribes handlers to the events of one category, such as "server". Each category has its own dispatcher,
 * so a slow handler only delays events of its own category.
 */
public final class EventSubscriber {

    private static final Logger LOGGER = Logger.getLogger(EventSubscriber.class.getName());

    private final NatsDispatcher dispatcher;
    private final NetworkCopy networkCopy;
    private final String subjectPrefix;

    public EventSubscriber(NatsClient natsClient, NetworkCopy networkCopy, String networkId, String category) {
        this.dispatcher = natsClient.openDispatcher();
        this.networkCopy = networkCopy;
        this.subjectPrefix = networkId + ".event." + category + ".";
    }

    public Subscription subscribe(String action, String eventName, EventDataHandler handler) {
        return dispatcher.subscribe(subjectPrefix + action, message -> {
            try {
                networkCopy.catchUpWithEvent(message);
                handler.handle(message.getData());
            } catch (Exception e) {
                LOGGER.log(Level.SEVERE, "Error handling " + eventName, e);
            }
        });
    }
}
