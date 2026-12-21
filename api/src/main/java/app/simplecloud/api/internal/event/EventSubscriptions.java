package app.simplecloud.api.internal.event;

import app.simplecloud.api.event.Subscription;
import app.simplecloud.api.internal.nats.NatsDispatcher;
import com.google.protobuf.Parser;

import java.util.function.Consumer;
import java.util.function.Function;
import java.util.logging.Level;
import java.util.logging.Logger;

/** Each event API has its own dispatcher so a slow handler only delays events in its category. */
public final class EventSubscriptions {

    private final NatsDispatcher dispatcher;
    private final String subjectPrefix;
    private final Logger logger;

    public EventSubscriptions(NatsDispatcher dispatcher, String networkId, String category, Logger logger) {
        this.dispatcher = dispatcher;
        this.subjectPrefix = networkId + ".event." + category + ".";
        this.logger = logger;
    }

    public <P, E> Subscription subscribe(
            String action,
            String eventName,
            Parser<P> parser,
            Function<P, E> toEvent,
            Consumer<E> handler
    ) {
        return dispatcher.subscribe(subjectPrefix + action, message -> {
            try {
                P payload = parser.parseFrom(message.getData());
                E event = toEvent.apply(payload);
                handler.accept(event);
            } catch (Exception e) {
                logger.log(Level.SEVERE, "Error handling " + eventName, e);
            }
        });
    }
}
