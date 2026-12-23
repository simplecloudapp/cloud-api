package app.simplecloud.api.internal.event;

import app.simplecloud.api.event.Subscription;
import app.simplecloud.api.internal.nats.NatsDispatcher;

import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Subscribes handlers to the events of one category, such as "server". Each category has its own dispatcher,
 * so a slow handler only delays events of its own category.
 */
public final class EventSubscriber {

    private final NatsDispatcher dispatcher;
    private final String subjectPrefix;
    private final Logger logger;

    public EventSubscriber(NatsDispatcher dispatcher, String networkId, String category, Logger logger) {
        this.dispatcher = dispatcher;
        this.subjectPrefix = networkId + ".event." + category + ".";
        this.logger = logger;
    }

    public Subscription subscribe(String action, String eventName, EventDataHandler handler) {
        return dispatcher.subscribe(subjectPrefix + action, message -> {
            try {
                handler.handle(message.getData());
            } catch (Exception e) {
                logger.log(Level.SEVERE, "Error handling " + eventName, e);
            }
        });
    }
}
