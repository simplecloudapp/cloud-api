package app.simplecloud.api.internal.event.persistentserver;

import app.simplecloud.api.event.Subscription;
import app.simplecloud.api.event.persistentserver.PersistentServerEventApi;
import app.simplecloud.api.internal.event.EventSubscriber;
import app.simplecloud.api.internal.nats.NatsClient;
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

    public PersistentServerEventApiImpl(NatsClient nats, String networkId) {
        this.eventSubscriber = new EventSubscriber(nats.openDispatcher(), networkId, "persistent-server", LOGGER);
    }

    @Override
    public Subscription onCreated(Consumer<app.simplecloud.api.event.persistentserver.PersistentServerCreatedEvent> handler) {
        return eventSubscriber.subscribe("created", "PersistentServerCreatedEvent",
                PersistentServerCreatedEvent.parser(), PersistentServerCreatedEventImpl::new, handler);
    }

    @Override
    public Subscription onStarted(Consumer<app.simplecloud.api.event.persistentserver.PersistentServerStartedEvent> handler) {
        return eventSubscriber.subscribe("started", "PersistentServerStartedEvent",
                PersistentServerStartedEvent.parser(), PersistentServerStartedEventImpl::new, handler);
    }

    @Override
    public Subscription onStopped(Consumer<app.simplecloud.api.event.persistentserver.PersistentServerStoppedEvent> handler) {
        return eventSubscriber.subscribe("stopped", "PersistentServerStoppedEvent",
                PersistentServerStoppedEvent.parser(), PersistentServerStoppedEventImpl::new, handler);
    }

    @Override
    public Subscription onUpdated(Consumer<app.simplecloud.api.event.persistentserver.PersistentServerUpdatedEvent> handler) {
        return eventSubscriber.subscribe("updated", "PersistentServerUpdatedEvent",
                PersistentServerUpdatedEvent.parser(), PersistentServerUpdatedEventImpl::new, handler);
    }

    @Override
    public Subscription onDeleted(Consumer<app.simplecloud.api.event.persistentserver.PersistentServerDeletedEvent> handler) {
        return eventSubscriber.subscribe("deleted", "PersistentServerDeletedEvent",
                PersistentServerDeletedEvent.parser(), PersistentServerDeletedEventImpl::new, handler);
    }
}
