package app.simplecloud.api.internal.nats;

import io.nats.client.Connection;
import io.nats.client.Dispatcher;
import io.nats.client.MessageHandler;
import io.nats.client.Subscription;

import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.logging.Level;
import java.util.logging.Logger;

/** One ordered group of handlers. Several callers may subscribe to the same subject. */
final class DispatcherSubscriptions {

    private static final Logger LOGGER = Logger.getLogger(DispatcherSubscriptions.class.getName());

    private final Map<NatsRegistration, Subscription> subscriptions = new LinkedHashMap<>();
    private final Connection connection;
    private final Dispatcher dispatcher;
    private volatile boolean delivering;

    DispatcherSubscriptions(Connection connection) {
        this.connection = connection;
        this.dispatcher = connection == null ? null : connection.createDispatcher();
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

    DispatcherSubscriptions bindTo(Connection connection) {
        DispatcherSubscriptions replacement = new DispatcherSubscriptions(connection);
        for (NatsRegistration registration : subscriptions.keySet()) {
            replacement.bind(registration);
        }
        return replacement;
    }

    private void bind(NatsRegistration registration) {
        if (dispatcher == null) {
            subscriptions.put(registration, null);
            return;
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
        } catch (IllegalStateException alreadyClosed) {
            LOGGER.log(Level.FINE, "NATS closed the dispatcher during failover", alreadyClosed);
        }
    }

    void drain() {
        if (dispatcher == null) {
            return;
        }
        try {
            dispatcher.drain(Duration.ofSeconds(1));
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        } catch (RuntimeException failure) {
            LOGGER.log(Level.FINE, "Could not drain NATS dispatcher", failure);
        }
    }
}
