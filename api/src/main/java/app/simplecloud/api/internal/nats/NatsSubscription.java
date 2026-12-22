package app.simplecloud.api.internal.nats;

import app.simplecloud.api.event.Subscription;
import io.nats.client.Message;
import io.nats.client.MessageHandler;

/** One handler on one subject. Once cancelled, it also drops the messages that jnats has already queued. */
final class NatsSubscription implements Subscription {

    private final String subject;
    private final MessageHandler handler;
    private final ResubscribingDispatcher dispatcher;
    private volatile boolean cancelled;

    NatsSubscription(String subject, MessageHandler handler, ResubscribingDispatcher dispatcher) {
        this.subject = subject;
        this.handler = handler;
        this.dispatcher = dispatcher;
    }

    String getSubject() {
        return subject;
    }

    void deliver(Message message) throws InterruptedException {
        if (!cancelled) {
            handler.onMessage(message);
        }
    }

    @Override
    public void unsubscribe() {
        cancel();
        dispatcher.remove(this);
    }

    void cancel() {
        cancelled = true;
    }
}
