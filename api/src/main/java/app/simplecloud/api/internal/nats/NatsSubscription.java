package app.simplecloud.api.internal.nats;

import app.simplecloud.api.event.Subscription;
import io.nats.client.Dispatcher;
import io.nats.client.Message;
import io.nats.client.MessageHandler;
import org.jetbrains.annotations.Nullable;

/**
 * One handler on one subject. Once it is cancelled or its connection is replaced, it also drops the messages
 * that jnats has already queued.
 */
final class NatsSubscription implements Subscription {

    private final String subject;
    private final MessageHandler handler;
    private final ResubscribingDispatcher dispatcher;
    private volatile boolean cancelled;
    // Belongs to the current connection. The dispatcher's lock guards it.
    private @Nullable io.nats.client.Subscription jnatsSubscription;

    NatsSubscription(String subject, MessageHandler handler, ResubscribingDispatcher dispatcher) {
        this.subject = subject;
        this.handler = handler;
        this.dispatcher = dispatcher;
    }

    void startReceiving(Dispatcher jnatsDispatcher) {
        jnatsSubscription = jnatsDispatcher.subscribe(subject, this::deliver);
    }

    void stopReceiving(Dispatcher jnatsDispatcher) {
        jnatsDispatcher.unsubscribe(jnatsSubscription);
    }

    @Override
    public void unsubscribe() {
        cancel();
        dispatcher.remove(this);
    }

    void cancel() {
        cancelled = true;
    }

    private void deliver(Message message) throws InterruptedException {
        if (!cancelled && dispatcher.isAttachedTo(message.getConnection())) {
            handler.onMessage(message);
        }
    }
}
