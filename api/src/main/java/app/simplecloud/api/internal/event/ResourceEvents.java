package app.simplecloud.api.internal.event;

import app.simplecloud.api.internal.networkcopy.NetworkCopy;
import app.simplecloud.api.internal.networkcopy.RevisionHeaders;
import app.simplecloud.api.internal.networkcopy.StateRevision;
import io.nats.client.Connection;
import io.nats.client.Dispatcher;
import io.nats.client.Message;
import io.nats.client.MessageHandler;
import io.nats.client.Subscription;

import java.util.concurrent.atomic.AtomicReference;

public final class ResourceEvents {

    private final Dispatcher dispatcher;
    private final String subjectPrefix;
    private final NetworkCopy networkCopy;

    ResourceEvents(Connection natsConnection, String networkId, String resource, NetworkCopy networkCopy) {
        // Waiting for a revision here must not block delivery of the batch that supplies it.
        this.dispatcher = natsConnection.createDispatcher(null);
        this.subjectPrefix = networkId + ".event." + resource + ".";
        this.networkCopy = networkCopy;
    }

    public app.simplecloud.api.event.Subscription subscribe(String action, MessageHandler handler) {
        // Empty until subscribe returns. A message before that comes before any unsubscribe.
        AtomicReference<Subscription> subscriptionHolder = new AtomicReference<>();
        MessageHandler waitingHandler = message -> waitForCopyThenHandle(message, subscriptionHolder, handler);
        Subscription subscription = dispatcher.subscribe(subjectPrefix + action, waitingHandler);
        subscriptionHolder.set(subscription);
        return new SubscriptionImpl(subscription);
    }

    private void waitForCopyThenHandle(
            Message message,
            AtomicReference<Subscription> subscriptionHolder,
            MessageHandler handler
    ) throws InterruptedException {
        StateRevision publishedRevision = RevisionHeaders.read(message);
        networkCopy.awaitEventRevision(publishedRevision);
        // jnats checks the subscription only before it calls this handler, so it misses an end during the wait.
        Subscription subscription = subscriptionHolder.get();
        boolean endedDuringWait = subscription != null && !subscription.isActive();
        if (endedDuringWait) {
            return;
        }
        handler.onMessage(message);
    }
}
