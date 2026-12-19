package app.simplecloud.api.internal.event.group;

import app.simplecloud.api.event.Subscription;
import app.simplecloud.api.event.group.GroupCreatedEvent;
import app.simplecloud.api.event.group.GroupDeletedEvent;
import app.simplecloud.api.event.group.GroupEventApi;
import app.simplecloud.api.event.group.GroupUpdatedEvent;
import app.simplecloud.api.internal.event.ResourceEvents;
import build.buf.gen.simplecloud.controller.v2.ServerGroupCreatedEvent;
import build.buf.gen.simplecloud.controller.v2.ServerGroupDeletedEvent;
import build.buf.gen.simplecloud.controller.v2.ServerGroupUpdatedEvent;
import io.nats.client.Message;

import java.util.function.Consumer;
import java.util.logging.Level;
import java.util.logging.Logger;

public class GroupEventApiImpl implements GroupEventApi {

    private static final Logger LOGGER = Logger.getLogger(GroupEventApiImpl.class.getName());

    private final ResourceEvents events;

    public GroupEventApiImpl(ResourceEvents events) {
        this.events = events;
    }

    @Override
    public Subscription onCreated(Consumer<GroupCreatedEvent> handler) {
        return events.subscribe("created", (Message msg) -> {
            try {
                ServerGroupCreatedEvent protoEvent = ServerGroupCreatedEvent.parseFrom(msg.getData());
                GroupCreatedEvent event = new GroupCreatedEventImpl(protoEvent);
                handler.accept(event);
            } catch (Exception e) {
                LOGGER.log(Level.SEVERE, "Error handling ServerGroupCreatedEvent", e);
            }
        });
    }

    @Override
    public Subscription onUpdated(Consumer<GroupUpdatedEvent> handler) {
        return events.subscribe("updated", (Message msg) -> {
            try {
                ServerGroupUpdatedEvent protoEvent = ServerGroupUpdatedEvent.parseFrom(msg.getData());
                GroupUpdatedEvent event = new GroupUpdatedEventImpl(protoEvent);
                handler.accept(event);
            } catch (Exception e) {
                LOGGER.log(Level.SEVERE, "Error handling ServerGroupUpdatedEvent", e);
            }
        });
    }

    @Override
    public Subscription onDeleted(Consumer<GroupDeletedEvent> handler) {
        return events.subscribe("deleted", (Message msg) -> {
            try {
                ServerGroupDeletedEvent protoEvent = ServerGroupDeletedEvent.parseFrom(msg.getData());
                GroupDeletedEvent event = new GroupDeletedEventImpl(protoEvent);
                handler.accept(event);
            } catch (Exception e) {
                LOGGER.log(Level.SEVERE, "Error handling ServerGroupDeletedEvent", e);
            }
        });
    }

}
