package app.simplecloud.api.internal.nats;

import app.simplecloud.api.event.Subscription;
import io.nats.client.MessageHandler;

final class SessionDispatcher implements NatsDispatcher {

    private final NatsSession session;
    private final long dispatcherId;

    SessionDispatcher(NatsSession session, long dispatcherId) {
        this.session = session;
        this.dispatcherId = dispatcherId;
    }

    @Override
    public Subscription subscribe(String subject, MessageHandler handler) {
        return session.subscribe(dispatcherId, subject, handler);
    }

    @Override
    public void close() {
        session.closeDispatcher(dispatcherId);
    }
}
