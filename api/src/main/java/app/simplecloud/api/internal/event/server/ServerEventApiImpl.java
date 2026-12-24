package app.simplecloud.api.internal.event.server;

import app.simplecloud.api.event.Subscription;
import app.simplecloud.api.event.server.ServerEventApi;
import app.simplecloud.api.internal.event.EventSubscriber;
import app.simplecloud.api.internal.nats.NatsClient;
import app.simplecloud.api.internal.networkcopy.NetworkCopy;
import build.buf.gen.simplecloud.controller.v2.ServerDeletedEvent;
import build.buf.gen.simplecloud.controller.v2.ServerStartedEvent;
import build.buf.gen.simplecloud.controller.v2.ServerStateChangedEvent;
import build.buf.gen.simplecloud.controller.v2.ServerStoppedEvent;
import build.buf.gen.simplecloud.controller.v2.ServerUpdatedEvent;

import java.util.function.Consumer;
import java.util.logging.Logger;

public class ServerEventApiImpl implements ServerEventApi {

    private static final Logger LOGGER = Logger.getLogger(ServerEventApiImpl.class.getName());

    private final EventSubscriber eventSubscriber;

    public ServerEventApiImpl(NatsClient natsClient, NetworkCopy networkCopy, String networkId) {
        this.eventSubscriber = new EventSubscriber(
                natsClient.openDispatcher(),
                networkCopy,
                networkId,
                "server",
                LOGGER
        );
    }

    @Override
    public Subscription onStarted(Consumer<app.simplecloud.api.event.server.ServerStartedEvent> handler) {
        return eventSubscriber.subscribe("started", "ServerStartedEvent", data -> {
            ServerStartedEvent payload = ServerStartedEvent.parseFrom(data);
            handler.accept(new ServerStartedEventImpl(payload));
        });
    }

    @Override
    public Subscription onStopped(Consumer<app.simplecloud.api.event.server.ServerStoppedEvent> handler) {
        return eventSubscriber.subscribe("stopped", "ServerStoppedEvent", data -> {
            ServerStoppedEvent payload = ServerStoppedEvent.parseFrom(data);
            handler.accept(new ServerStoppedEventImpl(payload));
        });
    }

    @Override
    public Subscription onStateChanged(Consumer<app.simplecloud.api.event.server.ServerStateChangedEvent> handler) {
        return eventSubscriber.subscribe("state-changed", "ServerStateChangedEvent", data -> {
            ServerStateChangedEvent payload = ServerStateChangedEvent.parseFrom(data);
            handler.accept(new ServerStateChangedEventImpl(payload));
        });
    }

    @Override
    public Subscription onDeleted(Consumer<app.simplecloud.api.event.server.ServerDeletedEvent> handler) {
        return eventSubscriber.subscribe("deleted", "ServerDeletedEvent", data -> {
            ServerDeletedEvent payload = ServerDeletedEvent.parseFrom(data);
            handler.accept(new ServerDeletedEventImpl(payload));
        });
    }

    @Override
    public Subscription onUpdated(Consumer<app.simplecloud.api.event.server.ServerUpdatedEvent> handler) {
        return eventSubscriber.subscribe("updated", "ServerUpdatedEvent", data -> {
            ServerUpdatedEvent payload = ServerUpdatedEvent.parseFrom(data);
            handler.accept(new ServerUpdatedEventImpl(payload));
        });
    }
}
