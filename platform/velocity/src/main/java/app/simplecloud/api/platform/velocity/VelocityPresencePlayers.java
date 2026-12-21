package app.simplecloud.api.platform.velocity;

import app.simplecloud.api.internal.integration.presence.ProxyPresenceTracker;
import app.simplecloud.api.presence.ProxyPresencePlayer;
import app.simplecloud.api.presence.ProxyPresencePlayerProvider;
import com.velocitypowered.api.proxy.Player;
import com.velocitypowered.api.proxy.ProxyServer;

import java.util.List;
import java.util.Locale;

/** The players on this proxy, as the controller compares them with its own list. */
final class VelocityPresencePlayers implements ProxyPresencePlayerProvider {

    private final ProxyServer proxyServer;
    private final ProxyPresenceTracker proxyPresenceTracker;

    VelocityPresencePlayers(ProxyServer proxyServer, ProxyPresenceTracker proxyPresenceTracker) {
        this.proxyServer = proxyServer;
        this.proxyPresenceTracker = proxyPresenceTracker;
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

        return proxyPresenceTracker.createSnapshot(
                player.getUniqueId().toString(),
                player.getUsername(),
                player.getUsername(),
                connectedServerName,
                locale != null ? locale.toString() : "en_US",
                player.getProtocolVersion().getProtocol(),
                player.isOnlineMode()
        );
    }
}
