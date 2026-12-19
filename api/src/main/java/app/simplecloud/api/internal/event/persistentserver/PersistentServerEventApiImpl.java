package app.simplecloud.api.internal.event.persistentserver;

import app.simplecloud.api.event.Subscription;
import app.simplecloud.api.event.persistentserver.PersistentServerEventApi;
import app.simplecloud.api.internal.event.ChangeEventDelivery;
import app.simplecloud.api.internal.event.SubscriptionImpl;
import build.buf.gen.simplecloud.controller.v2.*;
import io.nats.client.Connection;
import io.nats.client.Dispatcher;
import io.nats.client.Message;

import java.util.function.Consumer;
import java.util.logging.Level;
import java.util.logging.Logger;

public class PersistentServerEventApiImpl implements PersistentServerEventApi {

    private static final Logger LOGGER = Logger.getLogger(PersistentServerEventApiImpl.class.getName());

    private final String networkId;
    private final Dispatcher dispatcher;
    private final ChangeEventDelivery changeEventDelivery;

    public PersistentServerEventApiImpl(Connection natsConnection, String networkId, ChangeEventDelivery changeEventDelivery) {
        this.networkId = networkId;
        this.dispatcher = natsConnection.createDispatcher(null);
        this.changeEventDelivery = changeEventDelivery;
    }

    @Override
    public Subscription onCreated(Consumer<app.simplecloud.api.event.persistentserver.PersistentServerCreatedEvent> handler) {
        String subject = networkId + ".event.persistent-server.created";
        io.nats.client.Subscription natsSub = dispatcher.subscribe(subject, (Message msg) -> {
            try {
                PersistentServerCreatedEvent protoEvent = PersistentServerCreatedEvent.parseFrom(msg.getData());
                app.simplecloud.api.event.persistentserver.PersistentServerCreatedEvent event = new PersistentServerCreatedEventImpl(protoEvent);
                changeEventDelivery.deliver(msg, event, handler);
            } catch (Exception e) {
                LOGGER.log(Level.SEVERE, "Error handling PersistentServerCreatedEvent", e);
            }
        });
        return new SubscriptionImpl(natsSub);
    }

    @Override
    public Subscription onStarted(Consumer<app.simplecloud.api.event.persistentserver.PersistentServerStartedEvent> handler) {
        String subject = networkId + ".event.persistent-server.started";
        io.nats.client.Subscription natsSub = dispatcher.subscribe(subject, (Message msg) -> {
            try {
                PersistentServerStartedEvent protoEvent = PersistentServerStartedEvent.parseFrom(msg.getData());
                app.simplecloud.api.event.persistentserver.PersistentServerStartedEvent event = new PersistentServerStartedEventImpl(protoEvent);
                changeEventDelivery.deliver(msg, event, handler);
            } catch (Exception e) {
                LOGGER.log(Level.SEVERE, "Error handling PersistentServerStartedEvent", e);
            }
        });
        return new SubscriptionImpl(natsSub);
    }

    @Override
    public Subscription onStopped(Consumer<app.simplecloud.api.event.persistentserver.PersistentServerStoppedEvent> handler) {
        String subject = networkId + ".event.persistent-server.stopped";
        io.nats.client.Subscription natsSub = dispatcher.subscribe(subject, (Message msg) -> {
            try {
                PersistentServerStoppedEvent protoEvent = PersistentServerStoppedEvent.parseFrom(msg.getData());
                app.simplecloud.api.event.persistentserver.PersistentServerStoppedEvent event = new PersistentServerStoppedEventImpl(protoEvent);
                changeEventDelivery.deliver(msg, event, handler);
            } catch (Exception e) {
                LOGGER.log(Level.SEVERE, "Error handling PersistentServerStoppedEvent", e);
            }
        });
        return new SubscriptionImpl(natsSub);
    }

    @Override
    public Subscription onUpdated(Consumer<app.simplecloud.api.event.persistentserver.PersistentServerUpdatedEvent> handler) {
        String subject = networkId + ".event.persistent-server.updated";
        io.nats.client.Subscription natsSub = dispatcher.subscribe(subject, (Message msg) -> {
            try {
                PersistentServerUpdatedEvent protoEvent = PersistentServerUpdatedEvent.parseFrom(msg.getData());
                app.simplecloud.api.event.persistentserver.PersistentServerUpdatedEvent event = new PersistentServerUpdatedEventImpl(protoEvent);
                changeEventDelivery.deliver(msg, event, handler);
            } catch (Exception e) {
                LOGGER.log(Level.SEVERE, "Error handling PersistentServerUpdatedEvent", e);
            }
        });
        return new SubscriptionImpl(natsSub);
    }

    @Override
    public Subscription onDeleted(Consumer<app.simplecloud.api.event.persistentserver.PersistentServerDeletedEvent> handler) {
        String subject = networkId + ".event.persistent-server.deleted";
        io.nats.client.Subscription natsSub = dispatcher.subscribe(subject, (Message msg) -> {
            try {
                PersistentServerDeletedEvent protoEvent = PersistentServerDeletedEvent.parseFrom(msg.getData());
                app.simplecloud.api.event.persistentserver.PersistentServerDeletedEvent event = new PersistentServerDeletedEventImpl(protoEvent);
                changeEventDelivery.deliver(msg, event, handler);
            } catch (Exception e) {
                LOGGER.log(Level.SEVERE, "Error handling PersistentServerDeletedEvent", e);
            }
        });
        return new SubscriptionImpl(natsSub);
    }

}
