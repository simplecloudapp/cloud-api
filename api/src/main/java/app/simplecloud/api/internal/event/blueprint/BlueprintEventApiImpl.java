package app.simplecloud.api.internal.event.blueprint;

import app.simplecloud.api.event.Subscription;
import app.simplecloud.api.event.blueprint.BlueprintEventApi;
import app.simplecloud.api.internal.event.EventSubscriber;
import build.buf.gen.simplecloud.controller.v2.BlueprintCreatedEvent;
import build.buf.gen.simplecloud.controller.v2.BlueprintDeletedEvent;
import build.buf.gen.simplecloud.controller.v2.BlueprintUpdatedEvent;

import java.util.function.Consumer;

public class BlueprintEventApiImpl implements BlueprintEventApi {

    private final EventSubscriber eventSubscriber;

    public BlueprintEventApiImpl(EventSubscriber eventSubscriber) {
        this.eventSubscriber = eventSubscriber;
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
