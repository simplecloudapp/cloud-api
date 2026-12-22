package app.simplecloud.api.internal.nats;

import app.simplecloud.api.event.Subscription;
import io.nats.client.MessageHandler;

/**
 * Runs its handlers one at a time, in the order the messages arrive. Only when the connection is replaced
 * can a handler that is still running overlap with the first one on the new connection.
 */
public interface NatsDispatcher extends AutoCloseable {
    Subscription subscribe(String subject, MessageHandler handler);

    @Override
    void close();
}
