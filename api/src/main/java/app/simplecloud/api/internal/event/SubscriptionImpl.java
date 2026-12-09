package app.simplecloud.api.internal.event;

import app.simplecloud.api.event.Subscription;

import java.util.concurrent.atomic.AtomicBoolean;

public final class SubscriptionImpl implements Subscription {

    private final Runnable remove;
    private final AtomicBoolean unsubscribed = new AtomicBoolean();

    public SubscriptionImpl(Runnable remove) {
        this.remove = remove;
    }

    @Override
    public void unsubscribe() {
        if (unsubscribed.compareAndSet(false, true)) {
            remove.run();
        }
    }
}
