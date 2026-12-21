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
import java.util.logging.Logger;

public class PlayerEventApiImpl implements PlayerEventApi {

    private static final Logger LOGGER = Logger.getLogger(PlayerEventApiImpl.class.getName());

    private final NatsClient nats;
    private final PlayerApi playerApi;
    private final EventSubscriber eventSubscriber;

    public PlayerEventApiImpl(NatsClient nats, String networkId, PlayerApi playerApi) {
        this.nats = nats;
        this.playerApi = playerApi;
        this.eventSubscriber = new EventSubscriber(nats.openDispatcher(), networkId, "player", LOGGER);
    }

    @Override
    public Subscription onLogin(Consumer<PlayerLoginEvent> handler) {
        return eventSubscriber.subscribe("login", "PlayerLoginEvent",
                build.buf.gen.simplecloud.player.v2.PlayerLoginEvent.parser(),
                payload -> new PlayerLoginEventImpl(payload, playerApi, nats), handler);
    }

    @Override
    public Subscription onDisconnect(Consumer<PlayerDisconnectEvent> handler) {
        return eventSubscriber.subscribe("disconnect", "PlayerDisconnectEvent",
                build.buf.gen.simplecloud.player.v2.PlayerDisconnectEvent.parser(),
                payload -> new PlayerDisconnectEventImpl(payload, playerApi, nats), handler);
    }

    @Override
    public Subscription onServerSwitch(Consumer<PlayerServerSwitchEvent> handler) {
        return eventSubscriber.subscribe("server-switch", "PlayerServerSwitchEvent",
                build.buf.gen.simplecloud.player.v2.PlayerServerSwitchEvent.parser(),
                payload -> new PlayerServerSwitchEventImpl(payload, playerApi, nats), handler);
    }

    @Override
    public Subscription onKick(Consumer<PlayerKickEvent> handler) {
        return eventSubscriber.subscribe("kick", "PlayerKickEvent",
                build.buf.gen.simplecloud.player.v2.PlayerKickEvent.parser(),
                payload -> new PlayerKickEventImpl(payload, playerApi, nats), handler);
    }

    @Override
    public Subscription onProfileChanged(Consumer<PlayerProfileChangedEvent> handler) {
        return eventSubscriber.subscribe("profile-changed", "PlayerProfileChangedEvent",
                build.buf.gen.simplecloud.player.v2.PlayerProfileChangedEvent.parser(),
                PlayerProfileChangedEventImpl::new, handler);
    }

    @Override
    public Subscription onClientSettingsUpdated(Consumer<PlayerClientSettingsUpdatedEvent> handler) {
        return eventSubscriber.subscribe("client-settings-updated", "PlayerClientSettingsUpdatedEvent",
                build.buf.gen.simplecloud.player.v2.PlayerClientSettingsUpdatedEvent.parser(),
                PlayerClientSettingsUpdatedEventImpl::new, handler);
    }
}
