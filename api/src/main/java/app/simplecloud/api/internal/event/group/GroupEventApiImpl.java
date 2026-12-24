package app.simplecloud.api.internal.event.group;

import app.simplecloud.api.event.Subscription;
import app.simplecloud.api.event.group.GroupCreatedEvent;
import app.simplecloud.api.event.group.GroupDeletedEvent;
import app.simplecloud.api.event.group.GroupEventApi;
import app.simplecloud.api.event.group.GroupUpdatedEvent;
import app.simplecloud.api.internal.event.EventSubscriber;
import app.simplecloud.api.internal.nats.NatsClient;
import app.simplecloud.api.internal.networkcopy.NetworkCopy;
import build.buf.gen.simplecloud.controller.v2.ServerGroupCreatedEvent;
import build.buf.gen.simplecloud.controller.v2.ServerGroupDeletedEvent;
import build.buf.gen.simplecloud.controller.v2.ServerGroupUpdatedEvent;

import java.util.function.Consumer;
import java.util.logging.Logger;

public class GroupEventApiImpl implements GroupEventApi {

    private static final Logger LOGGER = Logger.getLogger(GroupEventApiImpl.class.getName());

    private final EventSubscriber eventSubscriber;

    public GroupEventApiImpl(NatsClient natsClient, NetworkCopy networkCopy, String networkId) {
        this.eventSubscriber = new EventSubscriber(
                natsClient.openDispatcher(),
                networkCopy,
                networkId,
                "group",
                LOGGER
        );
    }

    @Override
    public Subscription onCreated(Consumer<GroupCreatedEvent> handler) {
        return eventSubscriber.subscribe("created", "ServerGroupCreatedEvent", data -> {
            ServerGroupCreatedEvent payload = ServerGroupCreatedEvent.parseFrom(data);
            handler.accept(new GroupCreatedEventImpl(payload));
        });
    }

    @Override
    public Subscription onUpdated(Consumer<GroupUpdatedEvent> handler) {
        return eventSubscriber.subscribe("updated", "ServerGroupUpdatedEvent", data -> {
            ServerGroupUpdatedEvent payload = ServerGroupUpdatedEvent.parseFrom(data);
            handler.accept(new GroupUpdatedEventImpl(payload));
        });
    }

    @Override
    public Subscription onDeleted(Consumer<GroupDeletedEvent> handler) {
        return eventSubscriber.subscribe("deleted", "ServerGroupDeletedEvent", data -> {
            ServerGroupDeletedEvent payload = ServerGroupDeletedEvent.parseFrom(data);
            handler.accept(new GroupDeletedEventImpl(payload));
        });
    }
}
