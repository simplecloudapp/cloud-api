package app.simplecloud.api.internal.event;

import app.simplecloud.api.internal.networkcopy.NetworkCopySynchronizer;
import app.simplecloud.api.internal.networkcopy.StateRevision;
import io.nats.client.Connection;
import io.nats.client.Dispatcher;
import io.nats.client.Message;
import io.nats.client.MessageHandler;
import io.nats.client.Subscription;

/**
 * The dispatcher for server, group and persistent server events. It hands an event to its handler once the network
 * copy holds the revision the controller published the event at, or after 3 seconds, so a handler that reads sees
 * the change. An event without revision headers is handed over at once.
 * The wait blocks this dispatcher's thread only; the network copy gets its batches on a dispatcher of its own.
 */
public final class StateEventDispatcher {

    private final Dispatcher dispatcher;
    private final NetworkCopySynchronizer networkCopySynchronizer;

    public StateEventDispatcher(Connection natsConnection, NetworkCopySynchronizer networkCopySynchronizer) {
        this.dispatcher = natsConnection.createDispatcher(null);
        this.networkCopySynchronizer = networkCopySynchronizer;
    }

    public Subscription subscribe(String subject, MessageHandler handler) {
        MessageHandler waitingHandler = message -> waitForCopyThenHandle(message, handler);
        return dispatcher.subscribe(subject, waitingHandler);
    }

    private void waitForCopyThenHandle(Message message, MessageHandler handler) throws InterruptedException {
        StateRevision publishedRevision = StateRevision.fromNatsHeaders(message.getHeaders());
        networkCopySynchronizer.waitUntilCopyHolds(publishedRevision);
        handler.onMessage(message);
    }
}
