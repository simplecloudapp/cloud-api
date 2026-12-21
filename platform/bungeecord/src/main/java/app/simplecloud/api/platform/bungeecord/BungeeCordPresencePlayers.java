package app.simplecloud.api.platform.bungeecord;

import app.simplecloud.api.internal.integration.presence.ProxyPresenceTracker;
import app.simplecloud.api.presence.ProxyPresencePlayer;
import app.simplecloud.api.presence.ProxyPresencePlayerProvider;
import net.md_5.bungee.api.ProxyServer;
import net.md_5.bungee.api.connection.ProxiedPlayer;

import java.util.List;
import java.util.Locale;

/** The players on this proxy, as the controller compares them with its own list. */
final class BungeeCordPresencePlayers implements ProxyPresencePlayerProvider {

    private final ProxyServer proxy;
    private final ProxyPresenceTracker proxyPresenceTracker;

    BungeeCordPresencePlayers(ProxyServer proxy, ProxyPresenceTracker proxyPresenceTracker) {
        this.proxy = proxy;
        this.proxyPresenceTracker = proxyPresenceTracker;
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

        return proxyPresenceTracker.createSnapshot(
                player.getUniqueId().toString(),
                player.getName(),
                player.getDisplayName(),
                connectedServerName,
                locale != null ? locale.toString() : "en_US",
                pendingConnection != null ? pendingConnection.getVersion() : 0,
                pendingConnection != null && pendingConnection.isOnlineMode()
        );
    }
}
