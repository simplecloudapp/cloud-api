package app.simplecloud.api.internal.event;

import app.simplecloud.api.event.Subscription;
import io.nats.client.Connection;
import io.nats.client.Dispatcher;
import io.nats.client.Message;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;
import java.util.logging.Level;
import java.util.logging.Logger;

public final class EventSubscriber {
    private static final Logger LOGGER = Logger.getLogger(EventSubscriber.class.getName());

    private final String networkId;
    private final Dispatcher dispatcher;
    private final Map<String, List<Handler<?>>> handlers = new HashMap<>();

    public EventSubscriber(Connection nats, String networkId) {
        this.networkId = networkId;
        this.dispatcher = nats.createDispatcher(null);
    }

    public <E> Subscription subscribe(String event, Parser<E> parser, Consumer<? super E> handler) {
        String subject = networkId + ".event." + event;
        Handler<E> entry = new Handler<>(subject, parser, handler);
        synchronized (handlers) {
            List<Handler<?>> subjectHandlers = handlers.get(subject);
            if (subjectHandlers == null) {
                subjectHandlers = new CopyOnWriteArrayList<>();
                handlers.put(subject, subjectHandlers);
                List<Handler<?>> delivered = subjectHandlers;
                dispatcher.subscribe(subject, message -> dispatch(delivered, message));
            }
            subjectHandlers.add(entry);
        }
        return new SubscriptionImpl(() -> remove(entry));
    }

    private void dispatch(List<Handler<?>> subjectHandlers, Message message) {
        for (Handler<?> handler : subjectHandlers) {
            handler.handle(message.getData());
        }
    }

    private void remove(Handler<?> entry) {
        synchronized (handlers) {
            List<Handler<?>> subjectHandlers = handlers.get(entry.subject());
            if (subjectHandlers == null || !subjectHandlers.remove(entry) || !subjectHandlers.isEmpty()) {
                return;
            }
            handlers.remove(entry.subject());
            if (dispatcher.isActive()) {
                dispatcher.unsubscribe(entry.subject());
            }
        }
    }

    @FunctionalInterface
    public interface Parser<E> {
        E parse(byte[] data) throws Exception;
    }

    private static final class Handler<E> {
        private final String subject;
        private final Parser<E> parser;
        private final Consumer<? super E> consumer;

        private Handler(String subject, Parser<E> parser, Consumer<? super E> consumer) {
            this.subject = subject;
            this.parser = parser;
            this.consumer = consumer;
        }

        String subject() {
            return subject;
        }

        void handle(byte[] data) {
            try {
                consumer.accept(parser.parse(data));
            } catch (Exception e) {
                LOGGER.log(Level.SEVERE, "Error handling event " + subject, e);
            }
        }
    }
}
