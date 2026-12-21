package app.simplecloud.api.internal.nats;

import io.nats.client.Message;
import io.nats.client.MessageHandler;

/** One cancellation covers both the new dispatcher and messages still queued on its predecessor. */
final class NatsRegistration {

    final String subject;
    private final MessageHandler handler;
    private volatile boolean cancelled;

    NatsRegistration(String subject, MessageHandler handler) {
        this.subject = subject;
        this.handler = handler;
    }

    void cancel() {
        cancelled = true;
    }

    void deliver(Message message) throws InterruptedException {
        if (!cancelled) {
            handler.onMessage(message);
        }
    }
}
