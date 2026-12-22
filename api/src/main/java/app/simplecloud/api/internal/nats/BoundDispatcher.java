package app.simplecloud.api.internal.nats;

import io.nats.client.Connection;
import io.nats.client.Dispatcher;
import io.nats.client.MessageHandler;
import io.nats.client.Subscription;
import org.jetbrains.annotations.Nullable;

import java.util.LinkedHashMap;
import java.util.Map;

/** One ordered group of handlers. Several callers may subscribe to the same subject. */
final class BoundDispatcher {

    private final Map<NatsRegistration, Subscription> subscriptions = new LinkedHashMap<>();
    // Null until the first connection. The handlers are kept, and rebindTo() binds them to it.
    private final @Nullable Connection connection;
    private @Nullable Dispatcher dispatcher;
    private volatile boolean delivering;

    BoundDispatcher(@Nullable Connection connection) {
        this.connection = connection;
    }

    // A replacement may receive messages before the other dispatchers have finished binding.
    void startDelivery() {
        delivering = true;
    }

    NatsRegistration subscribe(String subject, MessageHandler handler) {
        NatsRegistration registration = new NatsRegistration(subject, handler);
        bind(registration);
        return registration;
    }

    void unsubscribe(NatsRegistration registration) {
        registration.cancel();
        Subscription subscription = subscriptions.remove(registration);
        if (subscription == null) {
            return;
        }
        try {
            dispatcher.unsubscribe(subscription);
        } catch (IllegalStateException failure) {
            if (dispatcher.isActive()) {
                throw failure;
            }
        }
    }

    BoundDispatcher rebindTo(Connection connection) {
        BoundDispatcher replacement = new BoundDispatcher(connection);
        for (NatsRegistration registration : subscriptions.keySet()) {
            replacement.bind(registration);
        }
        return replacement;
    }

    private void bind(NatsRegistration registration) {
        if (connection == null) {
            subscriptions.put(registration, null);
            return;
        }
        if (dispatcher == null) {
            dispatcher = connection.createDispatcher();
        }
        Subscription subscription = dispatcher.subscribe(registration.subject, message -> {
            if (delivering) {
                registration.deliver(message);
            }
        });
        subscriptions.put(registration, subscription);
    }

    void close() {
        for (NatsRegistration registration : subscriptions.keySet()) {
            registration.cancel();
        }
        if (dispatcher == null) {
            return;
        }
        try {
            connection.closeDispatcher(dispatcher);
        } catch (IllegalStateException | IllegalArgumentException failure) {
            // jnats can stop a dispatcher before it marks the connection closed.
            if (dispatcher.isActive()) {
                throw failure;
            }
        }
    }
}
