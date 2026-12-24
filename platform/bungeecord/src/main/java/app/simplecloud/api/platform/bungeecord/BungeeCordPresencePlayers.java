package app.simplecloud.api.platform.bungeecord;

import app.simplecloud.api.internal.integration.player.PlayerSessions;
import app.simplecloud.api.presence.ProxyPresencePlayer;
import app.simplecloud.api.presence.ProxyPresencePlayerProvider;
import net.md_5.bungee.api.ProxyServer;
import net.md_5.bungee.api.connection.ProxiedPlayer;

import java.util.List;
import java.util.Locale;

/** The players on this proxy, as the controller compares them with its own list. */
final class BungeeCordPresencePlayers implements ProxyPresencePlayerProvider {

    private final ProxyServer proxy;
    private final String proxyName;
    private final PlayerSessions playerSessions;

    BungeeCordPresencePlayers(ProxyServer proxy, String proxyName, PlayerSessions playerSessions) {
        this.proxy = proxy;
        this.proxyName = proxyName;
        this.playerSessions = playerSessions;
    }

    @Override
    public List<ProxyPresencePlayer> getProxyPresencePlayers() {
        return proxy.getPlayers().stream()
                .map(this::toPresencePlayer)
                .toList();
    }

    private ProxyPresencePlayer toPresencePlayer(ProxiedPlayer player) {
        String connectedServerName = player.getServer() != null ? player.getServer().getInfo().getName() : "";
        Locale locale = player.getLocale();
        var pendingConnection = player.getPendingConnection();

        return new ProxyPresencePlayer(
                player.getUniqueId().toString(),
                player.getName(),
                player.getDisplayName(),
                connectedServerName,
                proxyName,
                playerSessions.getLoginTimeMillis(player.getUniqueId()),
                locale != null ? locale.toString() : "en_US",
                pendingConnection != null ? pendingConnection.getVersion() : 0,
                pendingConnection != null && pendingConnection.isOnlineMode(),
                playerSessions.findSessionId(player.getUniqueId())
        );
    }
}
