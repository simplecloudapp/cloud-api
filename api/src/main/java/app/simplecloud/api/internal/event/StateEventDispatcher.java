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
 * copy holds the revision the controller published the event at, or after 3 seconds. So a read in the handler sees
 * the change while the copy answers. While it does not, the read goes over HTTP through the query cache, as without
 * the copy, and can return an entry cached before the event. An event without revision headers is handed over at once.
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
        networkCopySynchronizer.awaitAndRequireRevision(publishedRevision);
        handler.onMessage(message);
    }
}
