package app.simplecloud.api.platform.velocity;

import app.simplecloud.api.internal.integration.player.PlayerSessions;
import app.simplecloud.api.presence.ProxyPresencePlayer;
import app.simplecloud.api.presence.ProxyPresencePlayerProvider;
import com.velocitypowered.api.proxy.Player;
import com.velocitypowered.api.proxy.ProxyServer;

import java.util.List;
import java.util.Locale;

/** The players on this proxy, as the controller compares them with its own list. */
final class VelocityPresencePlayers implements ProxyPresencePlayerProvider {

    private final ProxyServer proxyServer;
    private final String proxyName;
    private final PlayerSessions playerSessions;

    VelocityPresencePlayers(ProxyServer proxyServer, String proxyName, PlayerSessions playerSessions) {
        this.proxyServer = proxyServer;
        this.proxyName = proxyName;
        this.playerSessions = playerSessions;
    }

    @Override
    public List<ProxyPresencePlayer> getProxyPresencePlayers() {
        return proxyServer.getAllPlayers().stream()
                .map(this::toPresencePlayer)
                .toList();
    }

    private ProxyPresencePlayer toPresencePlayer(Player player) {
        String connectedServerName = player.getCurrentServer()
                .map(serverConnection -> serverConnection.getServerInfo().getName())
                .orElse("");
        Locale locale = player.getEffectiveLocale();

        return new ProxyPresencePlayer(
                player.getUniqueId().toString(),
                player.getUsername(),
                player.getUsername(),
                connectedServerName,
                proxyName,
                playerSessions.getLoginTimeMillis(player.getUniqueId()),
                locale != null ? locale.toString() : "en_US",
                player.getProtocolVersion().getProtocol(),
                player.isOnlineMode(),
                playerSessions.findSessionId(player.getUniqueId())
        );
    }
}
