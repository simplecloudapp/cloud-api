package app.simplecloud.api.internal.event.player;

import app.simplecloud.api.internal.nats.NatsClient;
import app.simplecloud.api.internal.player.CloudPlayerImpl;
import app.simplecloud.api.player.CloudPlayer;
import app.simplecloud.api.player.PlayerApi;
import build.buf.gen.simplecloud.player.v2.PlayerConfig;

import java.util.UUID;

import static app.simplecloud.api.internal.event.player.PlayerEventMapper.emptyToNull;
import static app.simplecloud.api.internal.event.player.PlayerEventMapper.toIsoTimestamp;

/** Creates the players that events carry. A player needs the API and NATS to act, an event does not. */
final class EventPlayerFactory {

    private final PlayerApi playerApi;
    private final NatsClient natsClient;

    EventPlayerFactory(PlayerApi playerApi, NatsClient natsClient) {
        this.playerApi = playerApi;
        this.natsClient = natsClient;
    }

    /** Uses {@code onlineByDefault} when the event does not say whether the player is online. */
    CloudPlayer createPlayer(String networkId, PlayerConfig config, boolean onlineByDefault) {
        return new CloudPlayerImpl(
                playerApi,
                natsClient,
                networkId,
                UUID.fromString(config.getUniqueId()),
                config.getName(),
                emptyToNull(config.getDisplayName()),
                emptyToNull(config.getConnectedProxyName()),
                emptyToNull(config.getConnectedServerName()),
                config.hasConnection() ? config.getConnection().getOnline() : onlineByDefault,
                config.getOnlineTimeSeconds(),
                emptyToNull(config.getSessionId()),
                toIsoTimestamp(config.getFirstSeen()),
                toIsoTimestamp(config.getLastSeen()),
                config.getPropertiesMap()
        );
    }
}
