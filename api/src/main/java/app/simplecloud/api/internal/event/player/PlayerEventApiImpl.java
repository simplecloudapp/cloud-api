package app.simplecloud.api.internal.event.player;

import app.simplecloud.api.event.Subscription;
import app.simplecloud.api.event.player.PlayerClientSettingsUpdatedEvent;
import app.simplecloud.api.event.player.PlayerDisconnectEvent;
import app.simplecloud.api.event.player.PlayerEventApi;
import app.simplecloud.api.event.player.PlayerKickEvent;
import app.simplecloud.api.event.player.PlayerLoginEvent;
import app.simplecloud.api.event.player.PlayerProfileChangedEvent;
import app.simplecloud.api.event.player.PlayerServerSwitchEvent;
import app.simplecloud.api.internal.event.EventSubscriber;
import app.simplecloud.api.internal.nats.NatsClient;
import app.simplecloud.api.player.PlayerApi;

import java.util.function.Consumer;

public class PlayerEventApiImpl implements PlayerEventApi {

    private final EventPlayerFactory playerFactory;
    private final EventSubscriber eventSubscriber;

    public PlayerEventApiImpl(EventSubscriber eventSubscriber, NatsClient natsClient, PlayerApi playerApi) {
        this.eventSubscriber = eventSubscriber;
        this.playerFactory = new EventPlayerFactory(playerApi, natsClient);
    }

    @Override
    public Subscription onLogin(Consumer<PlayerLoginEvent> handler) {
        return eventSubscriber.subscribe("login", "PlayerLoginEvent", data -> {
            var payload = build.buf.gen.simplecloud.player.v2.PlayerLoginEvent.parseFrom(data);
            handler.accept(new PlayerLoginEventImpl(payload, playerFactory));
        });
    }

    @Override
    public Subscription onDisconnect(Consumer<PlayerDisconnectEvent> handler) {
        return eventSubscriber.subscribe("disconnect", "PlayerDisconnectEvent", data -> {
            var payload = build.buf.gen.simplecloud.player.v2.PlayerDisconnectEvent.parseFrom(data);
            handler.accept(new PlayerDisconnectEventImpl(payload, playerFactory));
        });
    }

    @Override
    public Subscription onServerSwitch(Consumer<PlayerServerSwitchEvent> handler) {
        return eventSubscriber.subscribe("server-switch", "PlayerServerSwitchEvent", data -> {
            var payload = build.buf.gen.simplecloud.player.v2.PlayerServerSwitchEvent.parseFrom(data);
            handler.accept(new PlayerServerSwitchEventImpl(payload, playerFactory));
        });
    }

    @Override
    public Subscription onKick(Consumer<PlayerKickEvent> handler) {
        return eventSubscriber.subscribe("kick", "PlayerKickEvent", data -> {
            var payload = build.buf.gen.simplecloud.player.v2.PlayerKickEvent.parseFrom(data);
            handler.accept(new PlayerKickEventImpl(payload, playerFactory));
        });
    }

    @Override
    public Subscription onProfileChanged(Consumer<PlayerProfileChangedEvent> handler) {
        return eventSubscriber.subscribe("profile-changed", "PlayerProfileChangedEvent", data -> {
            var payload = build.buf.gen.simplecloud.player.v2.PlayerProfileChangedEvent.parseFrom(data);
            handler.accept(new PlayerProfileChangedEventImpl(payload));
        });
    }

    @Override
    public Subscription onClientSettingsUpdated(Consumer<PlayerClientSettingsUpdatedEvent> handler) {
        return eventSubscriber.subscribe("client-settings-updated", "PlayerClientSettingsUpdatedEvent", data -> {
            var payload = build.buf.gen.simplecloud.player.v2.PlayerClientSettingsUpdatedEvent.parseFrom(data);
            handler.accept(new PlayerClientSettingsUpdatedEventImpl(payload));
        });
    }
}
