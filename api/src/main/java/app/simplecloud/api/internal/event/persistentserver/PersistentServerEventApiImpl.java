package app.simplecloud.api.internal.event.persistentserver;

import app.simplecloud.api.event.Subscription;
import app.simplecloud.api.event.persistentserver.PersistentServerEventApi;
import app.simplecloud.api.internal.event.ResourceEvents;
import build.buf.gen.simplecloud.controller.v2.*;
import io.nats.client.Message;

import java.util.function.Consumer;
import java.util.logging.Level;
import java.util.logging.Logger;

public class PersistentServerEventApiImpl implements PersistentServerEventApi {

    private static final Logger LOGGER = Logger.getLogger(PersistentServerEventApiImpl.class.getName());

    private final ResourceEvents events;

    public PersistentServerEventApiImpl(ResourceEvents events) {
        this.events = events;
    }

    @Override
    public Subscription onCreated(Consumer<app.simplecloud.api.event.persistentserver.PersistentServerCreatedEvent> handler) {
        return events.subscribe("created", (Message msg) -> {
            try {
                PersistentServerCreatedEvent protoEvent = PersistentServerCreatedEvent.parseFrom(msg.getData());
                app.simplecloud.api.event.persistentserver.PersistentServerCreatedEvent event = new PersistentServerCreatedEventImpl(protoEvent);
                handler.accept(event);
            } catch (Exception e) {
                LOGGER.log(Level.SEVERE, "Error handling PersistentServerCreatedEvent", e);
            }
        });
    }

    @Override
    public Subscription onStarted(Consumer<app.simplecloud.api.event.persistentserver.PersistentServerStartedEvent> handler) {
        return events.subscribe("started", (Message msg) -> {
            try {
                PersistentServerStartedEvent protoEvent = PersistentServerStartedEvent.parseFrom(msg.getData());
                app.simplecloud.api.event.persistentserver.PersistentServerStartedEvent event = new PersistentServerStartedEventImpl(protoEvent);
                handler.accept(event);
            } catch (Exception e) {
                LOGGER.log(Level.SEVERE, "Error handling PersistentServerStartedEvent", e);
            }
        });
    }

    @Override
    public Subscription onStopped(Consumer<app.simplecloud.api.event.persistentserver.PersistentServerStoppedEvent> handler) {
        return events.subscribe("stopped", (Message msg) -> {
            try {
                PersistentServerStoppedEvent protoEvent = PersistentServerStoppedEvent.parseFrom(msg.getData());
                app.simplecloud.api.event.persistentserver.PersistentServerStoppedEvent event = new PersistentServerStoppedEventImpl(protoEvent);
                handler.accept(event);
            } catch (Exception e) {
                LOGGER.log(Level.SEVERE, "Error handling PersistentServerStoppedEvent", e);
            }
        });
    }

    @Override
    public Subscription onUpdated(Consumer<app.simplecloud.api.event.persistentserver.PersistentServerUpdatedEvent> handler) {
        return events.subscribe("updated", (Message msg) -> {
            try {
                PersistentServerUpdatedEvent protoEvent = PersistentServerUpdatedEvent.parseFrom(msg.getData());
                app.simplecloud.api.event.persistentserver.PersistentServerUpdatedEvent event = new PersistentServerUpdatedEventImpl(protoEvent);
                handler.accept(event);
            } catch (Exception e) {
                LOGGER.log(Level.SEVERE, "Error handling PersistentServerUpdatedEvent", e);
            }
        });
    }

    @Override
    public Subscription onDeleted(Consumer<app.simplecloud.api.event.persistentserver.PersistentServerDeletedEvent> handler) {
        return events.subscribe("deleted", (Message msg) -> {
            try {
                PersistentServerDeletedEvent protoEvent = PersistentServerDeletedEvent.parseFrom(msg.getData());
                app.simplecloud.api.event.persistentserver.PersistentServerDeletedEvent event = new PersistentServerDeletedEventImpl(protoEvent);
                handler.accept(event);
            } catch (Exception e) {
                LOGGER.log(Level.SEVERE, "Error handling PersistentServerDeletedEvent", e);
            }
        });
    }

}
