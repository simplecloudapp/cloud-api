package app.simplecloud.api.internal.event;

import app.simplecloud.api.internal.networkcopy.NetworkCopySynchronizer;
import app.simplecloud.api.internal.networkcopy.StateRevision;
import io.nats.client.Connection;
import io.nats.client.Dispatcher;
import io.nats.client.Message;
import io.nats.client.MessageHandler;
import io.nats.client.Subscription;

import java.util.concurrent.atomic.AtomicReference;

/**
 * The dispatcher for server, group and persistent server events. It hands an event to its handler once the network
 * copy holds the revision the controller published the event at, or after 3 seconds. So a read in the handler sees
 * the change while the copy answers. While it does not, the read goes over HTTP through the query cache, as without
 * the copy, and can return an entry cached before the event. An event without revision headers is handed over at once.
 * An event whose subscription ends during the wait is dropped.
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
        // Empty until subscribe returns. A message before that comes before any unsubscribe.
        AtomicReference<Subscription> subscriptionHolder = new AtomicReference<>();
        MessageHandler waitingHandler = message -> waitForCopyThenHandle(message, subscriptionHolder, handler);
        Subscription subscription = dispatcher.subscribe(subject, waitingHandler);
        subscriptionHolder.set(subscription);
        return subscription;
    }

    private void waitForCopyThenHandle(
            Message message,
            AtomicReference<Subscription> subscriptionHolder,
            MessageHandler handler
    ) throws InterruptedException {
        StateRevision publishedRevision = StateRevision.fromNatsHeaders(message.getHeaders());
        networkCopySynchronizer.awaitAndRequireRevision(publishedRevision);
        // jnats checks the subscription only before it calls this handler, so it misses an end during the wait.
        Subscription subscription = subscriptionHolder.get();
        boolean endedDuringWait = subscription != null && !subscription.isActive();
        if (endedDuringWait) {
            return;
        }
        handler.onMessage(message);
    }
}
