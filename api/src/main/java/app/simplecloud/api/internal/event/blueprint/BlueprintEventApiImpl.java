package app.simplecloud.api.internal.event.blueprint;

import app.simplecloud.api.event.Subscription;
import app.simplecloud.api.event.blueprint.BlueprintEventApi;
import app.simplecloud.api.internal.event.EventSubscriber;
import app.simplecloud.api.internal.nats.NatsClient;
import build.buf.gen.simplecloud.controller.v2.BlueprintCreatedEvent;
import build.buf.gen.simplecloud.controller.v2.BlueprintDeletedEvent;
import build.buf.gen.simplecloud.controller.v2.BlueprintUpdatedEvent;

import java.util.function.Consumer;
import java.util.logging.Logger;

public class BlueprintEventApiImpl implements BlueprintEventApi {

    private static final Logger LOGGER = Logger.getLogger(BlueprintEventApiImpl.class.getName());

    private final EventSubscriber eventSubscriber;

    public BlueprintEventApiImpl(NatsClient nats, String networkId) {
        this.eventSubscriber = new EventSubscriber(nats.openDispatcher(), networkId, "blueprint", LOGGER);
    }

    @Override
    public Subscription onCreated(Consumer<app.simplecloud.api.event.blueprint.BlueprintCreatedEvent> handler) {
        return eventSubscriber.subscribe("created", "BlueprintCreatedEvent",
                BlueprintCreatedEvent.parser(), BlueprintCreatedEventImpl::new, handler);
    }

    @Override
    public Subscription onUpdated(Consumer<app.simplecloud.api.event.blueprint.BlueprintUpdatedEvent> handler) {
        return eventSubscriber.subscribe("updated", "BlueprintUpdatedEvent",
                BlueprintUpdatedEvent.parser(), BlueprintUpdatedEventImpl::new, handler);
    }

    @Override
    public Subscription onDeleted(Consumer<app.simplecloud.api.event.blueprint.BlueprintDeletedEvent> handler) {
        return eventSubscriber.subscribe("deleted", "BlueprintDeletedEvent",
                BlueprintDeletedEvent.parser(), BlueprintDeletedEventImpl::new, handler);
    }
}
