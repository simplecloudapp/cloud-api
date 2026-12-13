package app.simplecloud.api.internal.event;

import app.simplecloud.api.internal.networkcopy.NetworkCopySynchronizer;
import app.simplecloud.api.internal.networkcopy.StateRevision;
import io.nats.client.Connection;
import io.nats.client.Dispatcher;
import io.nats.client.Message;
import io.nats.client.MessageHandler;
import io.nats.client.Subscription;

import java.util.concurrent.atomic.AtomicReference;

public final class StateEventDispatcher {

    private final Dispatcher dispatcher;
    private final NetworkCopySynchronizer networkCopySynchronizer;

    public StateEventDispatcher(Connection natsConnection, NetworkCopySynchronizer networkCopySynchronizer) {
        // Waiting for a revision here must not block delivery of the batch that supplies it.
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
