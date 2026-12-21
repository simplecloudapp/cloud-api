package app.simplecloud.api.internal.nats;

import io.nats.client.Connection;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;

final class NatsConnectionLifecycle {

    private final ActiveNatsConnection activeConnection;
    private final List<NatsSubscriber> subscribers = new CopyOnWriteArrayList<>();
    private final CompletableFuture<Void> firstConnection = new CompletableFuture<>();

    NatsConnectionLifecycle(ActiveNatsConnection activeConnection) {
        this.activeConnection = activeConnection;
    }

    void startSubscriber(NatsSubscriber subscriber, Connection connection) {
        subscribers.add(subscriber);
        try {
            subscriber.start(connection);
        } catch (RuntimeException | Error failure) {
            subscribers.remove(subscriber);
            subscriber.close();
            throw failure;
        }
        firstConnection.thenRunAsync(subscriber::onFirstConnection, Thread::startVirtualThread);
    }

    void onFirstConnection() {
        firstConnection.complete(null);
    }

    boolean reportConnectionChange(Connection source) {
        synchronized (activeConnection) {
            if (source != activeConnection.current()) {
                return false;
            }
            notifySubscribers();
            return true;
        }
    }

    @Nullable Connection switchTo(Connection replacement) {
        // Keep message checks out of the gap between invalidating the old data and installing the replacement.
        synchronized (activeConnection) {
            Connection previous = activeConnection.current();
            if (previous != null) {
                notifySubscribers();
            }
            activeConnection.setCurrent(replacement);
            return previous;
        }
    }

    private void notifySubscribers() {
        for (NatsSubscriber subscriber : subscribers) {
            subscriber.onConnectionChanged();
        }
    }

    void closeSubscribers() {
        for (NatsSubscriber subscriber : subscribers) {
            subscriber.close();
        }
        subscribers.clear();
    }
}
