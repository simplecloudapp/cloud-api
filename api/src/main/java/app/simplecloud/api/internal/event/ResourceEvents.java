package app.simplecloud.api.internal.event;

import app.simplecloud.api.event.Subscription;
import app.simplecloud.api.internal.state.NetworkStateClient;
import io.nats.client.Connection;
import io.nats.client.Dispatcher;
import io.nats.client.MessageHandler;

public final class ResourceEvents {
    private final Dispatcher dispatcher;
    private final String prefix;
    private final NetworkStateClient state;

    ResourceEvents(Connection connection, String networkId, String resource, NetworkStateClient state) {
        this.dispatcher = connection.createDispatcher(null);
        this.prefix = networkId + ".event." + resource + ".";
        this.state = state;
    }

    public Subscription subscribe(String action, MessageHandler handler) {
        return new SubscriptionImpl(dispatcher.subscribe(prefix + action, message -> {
            state.beforeEvent(message);
            handler.onMessage(message);
        }));
    }
}
