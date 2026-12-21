package app.simplecloud.api.internal.nats;

import app.simplecloud.api.event.Subscription;
import io.nats.client.MessageHandler;

/** Delivers messages to its handlers in order. */
public interface NatsDispatcher extends AutoCloseable {
    Subscription subscribe(String subject, MessageHandler handler);

    /** Stops receiving new messages and lets the queued handlers finish. */
    void drain();

    @Override
    void close();
}
