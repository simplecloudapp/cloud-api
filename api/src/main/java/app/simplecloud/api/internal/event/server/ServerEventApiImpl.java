package app.simplecloud.api.internal.event.server;

import app.simplecloud.api.event.Subscription;
import app.simplecloud.api.event.server.ServerEventApi;
import app.simplecloud.api.internal.event.ResourceEvents;
import build.buf.gen.simplecloud.controller.v2.ServerDeletedEvent;
import build.buf.gen.simplecloud.controller.v2.ServerStartedEvent;
import build.buf.gen.simplecloud.controller.v2.ServerStateChangedEvent;
import build.buf.gen.simplecloud.controller.v2.ServerStoppedEvent;
import build.buf.gen.simplecloud.controller.v2.ServerUpdatedEvent;
import io.nats.client.Message;

import java.util.function.Consumer;
import java.util.logging.Level;
import java.util.logging.Logger;

public class ServerEventApiImpl implements ServerEventApi {

    private static final Logger LOGGER = Logger.getLogger(ServerEventApiImpl.class.getName());

    private final ResourceEvents events;

    public ServerEventApiImpl(ResourceEvents events) {
        this.events = events;
    }

    @Override
    public Subscription onStarted(Consumer<app.simplecloud.api.event.server.ServerStartedEvent> handler) {
        return events.subscribe("started", (Message msg) -> {
            try {
                ServerStartedEvent protoEvent = ServerStartedEvent.parseFrom(msg.getData());
                app.simplecloud.api.event.server.ServerStartedEvent event = new ServerStartedEventImpl(protoEvent);
                handler.accept(event);
            } catch (Exception e) {
                LOGGER.log(Level.SEVERE, "Error handling ServerStartedEvent", e);
            }
        });
    }

    @Override
    public Subscription onStopped(Consumer<app.simplecloud.api.event.server.ServerStoppedEvent> handler) {
        return events.subscribe("stopped", (Message msg) -> {
            try {
                ServerStoppedEvent protoEvent = ServerStoppedEvent.parseFrom(msg.getData());
                app.simplecloud.api.event.server.ServerStoppedEvent event = new ServerStoppedEventImpl(protoEvent);
                handler.accept(event);
            } catch (Exception e) {
                LOGGER.log(Level.SEVERE, "Error handling ServerStoppedEvent", e);
            }
        });
    }

    @Override
    public Subscription onStateChanged(Consumer<app.simplecloud.api.event.server.ServerStateChangedEvent> handler) {
        return events.subscribe("state-changed", (Message msg) -> {
            try {
                ServerStateChangedEvent protoEvent = ServerStateChangedEvent.parseFrom(msg.getData());
                app.simplecloud.api.event.server.ServerStateChangedEvent event = new ServerStateChangedEventImpl(protoEvent);
                handler.accept(event);
            } catch (Exception e) {
                LOGGER.log(Level.SEVERE, "Error handling ServerStateChangedEvent", e);
            }
        });
    }

    @Override
    public Subscription onDeleted(Consumer<app.simplecloud.api.event.server.ServerDeletedEvent> handler) {
        return events.subscribe("deleted", (Message msg) -> {
            try {
                ServerDeletedEvent protoEvent = ServerDeletedEvent.parseFrom(msg.getData());
                app.simplecloud.api.event.server.ServerDeletedEvent event = new ServerDeletedEventImpl(protoEvent);
                handler.accept(event);
            } catch (Exception e) {
                LOGGER.log(Level.SEVERE, "Error handling ServerDeletedEvent", e);
            }
        });
    }

    @Override
    public Subscription onUpdated(Consumer<app.simplecloud.api.event.server.ServerUpdatedEvent> handler) {
        return events.subscribe("updated", (Message msg) -> {
            try {
                ServerUpdatedEvent protoEvent = ServerUpdatedEvent.parseFrom(msg.getData());
                app.simplecloud.api.event.server.ServerUpdatedEvent event = new ServerUpdatedEventImpl(protoEvent);
                handler.accept(event);
            } catch (Exception e) {
                LOGGER.log(Level.SEVERE, "Error handling ServerUpdatedEvent", e);
            }
        });
    }

}
