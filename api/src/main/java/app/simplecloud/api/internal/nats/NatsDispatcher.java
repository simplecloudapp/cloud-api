package app.simplecloud.api.internal.nats;

import app.simplecloud.api.event.Subscription;
import io.nats.client.MessageHandler;

/**
 * Invokes handlers one at a time in delivery order on each broker connection.
 * A replacement connection can start delivery while an old handler is still running.
 */
public interface NatsDispatcher extends AutoCloseable {
    Subscription subscribe(String subject, MessageHandler handler);

    @Override
    void close();
}
