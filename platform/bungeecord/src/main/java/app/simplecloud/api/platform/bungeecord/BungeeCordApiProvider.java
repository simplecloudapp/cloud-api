package app.simplecloud.api.platform.bungeecord;

import app.simplecloud.api.CloudApiOptions;
import app.simplecloud.api.internal.PlatformClient;
import app.simplecloud.api.internal.integration.heap.HeapUsageReporter;
import app.simplecloud.api.internal.integration.player.PlayerCommandHandler;
import app.simplecloud.api.internal.integration.player.PlayerSessionReporter;
import app.simplecloud.api.internal.integration.presence.ProxyPresenceResponder;
import app.simplecloud.api.internal.integration.presence.ProxyPresenceTracker;
import app.simplecloud.api.internal.nats.NatsClient;
import app.simplecloud.api.presence.ProxyPresencePlayer;
import app.simplecloud.api.presence.ProxyPresencePlayerProvider;
import app.simplecloud.api.runtime.SimpleCloudRuntime;
import app.simplecloud.api.platform.shared.LuckPermsPrimaryGroupSynchronizer;
import app.simplecloud.api.platform.shared.LuckPermsSynchronizer;
import net.kyori.adventure.platform.bungeecord.BungeeAudiences;
import net.md_5.bungee.api.connection.ProxiedPlayer;
import net.md_5.bungee.api.plugin.Plugin;
import net.luckperms.api.LuckPermsProvider;

import java.util.List;
import java.util.Locale;

public class BungeeCordApiProvider extends Plugin implements ProxyPresencePlayerProvider {

    private PlatformClient client;
    private String proxyName;
    private PlayerSessionReporter playerSessionReporter;
    private PlayerCommandHandler playerCommandHandler;
    private ProxyPresenceTracker proxyPresenceTracker;
    private ProxyPresenceResponder proxyPresenceResponder;
    private LuckPermsSynchronizer luckPermsSynchronizer;
    private HeapUsageReporter heapUsageReporter;

    private BungeeAudiences bungeeAudiences;

    @Override
    public void onEnable() {
        this.client = PlatformClient.open(CloudApiOptions.DEFAULT);
        NatsClient messaging = client.messaging();
        String networkId = client.api().getNetworkId();
        String serverId = SimpleCloudRuntime.serverId();

        // Stop LuckPerms first on disable, even if a later startup step fails.
        this.luckPermsSynchronizer = startLuckPermsSynchronizer();
        this.heapUsageReporter = new HeapUsageReporter(messaging, networkId, serverId);
        heapUsageReporter.start();
        this.proxyName = SimpleCloudRuntime.serverName();
        this.playerSessionReporter = new PlayerSessionReporter(messaging, networkId, client.executor());
        this.playerCommandHandler = new PlayerCommandHandler(
                messaging, networkId, client.executor(), new BungeeCordPlayers(getProxy())
        );
        this.proxyPresenceTracker = new ProxyPresenceTracker(proxyName);
        this.proxyPresenceResponder = new ProxyPresenceResponder(messaging, networkId, serverId, this);

        this.bungeeAudiences = BungeeAudiences.create(this);

        getLogger().info("SimpleCloud v3 API provider initialized!");
        getProxy().getPluginManager().registerListener(this, new PlayerConnectionListener(
                this,
                playerSessionReporter,
                proxyPresenceTracker,
                proxyName,
                luckPermsSynchronizer
        ));

        playerCommandHandler.start();
        proxyPresenceResponder.start();
    }

    @Override
    public void onDisable() {
        getLogger().info("SimpleCloud v3 API provider uninitialized!");
        luckPermsSynchronizer.stop();
        heapUsageReporter.stop();
        proxyPresenceResponder.stop();
        playerCommandHandler.stop();

        if (bungeeAudiences != null) {
            bungeeAudiences.close();
        }
        client.close();
    }

    private LuckPermsSynchronizer startLuckPermsSynchronizer() {
        if (getProxy().getPluginManager().getPlugin("LuckPerms") == null) {
            return LuckPermsSynchronizer.DISABLED;
        }
        try {
            LuckPermsPrimaryGroupSynchronizer primaryGroupSynchronizer = new LuckPermsPrimaryGroupSynchronizer(
                    client.api(),
                    LuckPermsProvider.get(),
                    this,
                    playerId -> getProxy().getPlayer(playerId) != null,
                    (message, cause) -> getLogger().log(java.util.logging.Level.SEVERE, message, cause)
            );
            primaryGroupSynchronizer.start();
            getLogger().info("LuckPerms primary group synchronization enabled");
            return primaryGroupSynchronizer;
        } catch (IllegalStateException exception) {
            getLogger().log(java.util.logging.Level.WARNING, "LuckPerms is present but its API is not available", exception);
            return LuckPermsSynchronizer.DISABLED;
        }
    }

    @Override
    public List<ProxyPresencePlayer> getProxyPresencePlayers() {
        return getProxy().getPlayers().stream()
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
