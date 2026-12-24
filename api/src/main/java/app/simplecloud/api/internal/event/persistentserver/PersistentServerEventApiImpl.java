package app.simplecloud.api.internal.event.persistentserver;

import app.simplecloud.api.event.Subscription;
import app.simplecloud.api.event.persistentserver.PersistentServerEventApi;
import app.simplecloud.api.internal.event.EventSubscriber;
import app.simplecloud.api.internal.nats.NatsClient;
import app.simplecloud.api.internal.networkcopy.NetworkCopy;
import build.buf.gen.simplecloud.controller.v2.PersistentServerCreatedEvent;
import build.buf.gen.simplecloud.controller.v2.PersistentServerDeletedEvent;
import build.buf.gen.simplecloud.controller.v2.PersistentServerStartedEvent;
import build.buf.gen.simplecloud.controller.v2.PersistentServerStoppedEvent;
import build.buf.gen.simplecloud.controller.v2.PersistentServerUpdatedEvent;

import java.util.function.Consumer;
import java.util.logging.Logger;

public class PersistentServerEventApiImpl implements PersistentServerEventApi {

    private static final Logger LOGGER = Logger.getLogger(PersistentServerEventApiImpl.class.getName());

    private final EventSubscriber eventSubscriber;

    public PersistentServerEventApiImpl(NatsClient natsClient, NetworkCopy networkCopy, String networkId) {
        this.eventSubscriber = new EventSubscriber(
                natsClient.openDispatcher(),
                networkCopy,
                networkId,
                "persistent-server",
                LOGGER
        );
    }

    @Override
    public Subscription onCreated(Consumer<app.simplecloud.api.event.persistentserver.PersistentServerCreatedEvent> handler) {
        return eventSubscriber.subscribe("created", "PersistentServerCreatedEvent", data -> {
            PersistentServerCreatedEvent payload = PersistentServerCreatedEvent.parseFrom(data);
            handler.accept(new PersistentServerCreatedEventImpl(payload));
        });
    }

    @Override
    public Subscription onStarted(Consumer<app.simplecloud.api.event.persistentserver.PersistentServerStartedEvent> handler) {
        return eventSubscriber.subscribe("started", "PersistentServerStartedEvent", data -> {
            PersistentServerStartedEvent payload = PersistentServerStartedEvent.parseFrom(data);
            handler.accept(new PersistentServerStartedEventImpl(payload));
        });
    }

    @Override
    public Subscription onStopped(Consumer<app.simplecloud.api.event.persistentserver.PersistentServerStoppedEvent> handler) {
        return eventSubscriber.subscribe("stopped", "PersistentServerStoppedEvent", data -> {
            PersistentServerStoppedEvent payload = PersistentServerStoppedEvent.parseFrom(data);
            handler.accept(new PersistentServerStoppedEventImpl(payload));
        });
    }

    @Override
    public Subscription onUpdated(Consumer<app.simplecloud.api.event.persistentserver.PersistentServerUpdatedEvent> handler) {
        return eventSubscriber.subscribe("updated", "PersistentServerUpdatedEvent", data -> {
            PersistentServerUpdatedEvent payload = PersistentServerUpdatedEvent.parseFrom(data);
            handler.accept(new PersistentServerUpdatedEventImpl(payload));
        });
    }

    @Override
    public Subscription onDeleted(Consumer<app.simplecloud.api.event.persistentserver.PersistentServerDeletedEvent> handler) {
        return eventSubscriber.subscribe("deleted", "PersistentServerDeletedEvent", data -> {
            PersistentServerDeletedEvent payload = PersistentServerDeletedEvent.parseFrom(data);
            handler.accept(new PersistentServerDeletedEventImpl(payload));
        });
    }
}
