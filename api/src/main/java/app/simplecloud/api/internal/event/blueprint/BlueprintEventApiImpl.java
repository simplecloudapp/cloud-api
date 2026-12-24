package app.simplecloud.api.internal.event.blueprint;

import app.simplecloud.api.event.Subscription;
import app.simplecloud.api.event.blueprint.BlueprintEventApi;
import app.simplecloud.api.internal.event.EventSubscriber;
import app.simplecloud.api.internal.nats.NatsClient;
import app.simplecloud.api.internal.networkcopy.NetworkCopy;
import build.buf.gen.simplecloud.controller.v2.BlueprintCreatedEvent;
import build.buf.gen.simplecloud.controller.v2.BlueprintDeletedEvent;
import build.buf.gen.simplecloud.controller.v2.BlueprintUpdatedEvent;

import java.util.function.Consumer;
import java.util.logging.Logger;

public class BlueprintEventApiImpl implements BlueprintEventApi {

    private static final Logger LOGGER = Logger.getLogger(BlueprintEventApiImpl.class.getName());

    private final EventSubscriber eventSubscriber;

    public BlueprintEventApiImpl(NatsClient natsClient, NetworkCopy networkCopy, String networkId) {
        this.eventSubscriber = new EventSubscriber(
                natsClient.openDispatcher(),
                networkCopy,
                networkId,
                "blueprint",
                LOGGER
        );
    }

    @Override
    public Subscription onCreated(Consumer<app.simplecloud.api.event.blueprint.BlueprintCreatedEvent> handler) {
        return eventSubscriber.subscribe("created", "BlueprintCreatedEvent", data -> {
            BlueprintCreatedEvent payload = BlueprintCreatedEvent.parseFrom(data);
            handler.accept(new BlueprintCreatedEventImpl(payload));
        });
    }

    @Override
    public Subscription onUpdated(Consumer<app.simplecloud.api.event.blueprint.BlueprintUpdatedEvent> handler) {
        return eventSubscriber.subscribe("updated", "BlueprintUpdatedEvent", data -> {
            BlueprintUpdatedEvent payload = BlueprintUpdatedEvent.parseFrom(data);
            handler.accept(new BlueprintUpdatedEventImpl(payload));
        });
    }

    @Override
    public Subscription onDeleted(Consumer<app.simplecloud.api.event.blueprint.BlueprintDeletedEvent> handler) {
        return eventSubscriber.subscribe("deleted", "BlueprintDeletedEvent", data -> {
            BlueprintDeletedEvent payload = BlueprintDeletedEvent.parseFrom(data);
            handler.accept(new BlueprintDeletedEventImpl(payload));
        });
    }
}
