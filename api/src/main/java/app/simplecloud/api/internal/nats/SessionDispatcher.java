package app.simplecloud.api.internal.nats;

import app.simplecloud.api.event.Subscription;
import io.nats.client.MessageHandler;

final class SessionDispatcher implements NatsDispatcher {

    private final SharedNatsConnection connection;
    private final long dispatcherId;

    SessionDispatcher(SharedNatsConnection connection) {
        this.connection = connection;
        this.dispatcherId = connection.openDispatcher();
    }

    @Override
    public Subscription subscribe(String subject, MessageHandler handler) {
        return connection.subscribe(dispatcherId, subject, handler);
    }

    @Override
    public void drain() {
        DispatcherSubscriptions removed = connection.removeDispatcher(dispatcherId);
        if (removed != null) {
            removed.drain();
        }
    }

    @Override
    public void close() {
        DispatcherSubscriptions removed = connection.removeDispatcher(dispatcherId);
        if (removed != null) {
            removed.close();
        }
    }
}
