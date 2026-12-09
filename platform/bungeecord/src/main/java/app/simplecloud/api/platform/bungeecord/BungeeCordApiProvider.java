package app.simplecloud.api.platform.bungeecord;

import app.simplecloud.api.CloudApi;
import app.simplecloud.api.internal.CloudApiImpl;
import app.simplecloud.api.internal.integration.heap.HeapUsageReporter;
import app.simplecloud.api.internal.integration.player.PlayerCommandHandler;
import app.simplecloud.api.internal.integration.player.PlayerSessionReporter;
import app.simplecloud.api.internal.integration.presence.ProxyPresenceResponder;
import app.simplecloud.api.internal.integration.presence.ProxyPresenceTracker;
import app.simplecloud.api.platform.bungeecord.player.BungeeCordPlayers;
import app.simplecloud.api.platform.bungeecord.player.PlayerConnectionListener;
import app.simplecloud.api.platform.shared.luckperms.LuckPermsPrimaryGroupSynchronizer;
import app.simplecloud.api.platform.shared.luckperms.LuckPermsSynchronizer;
import app.simplecloud.api.platform.shared.player.ProxyPlayerSessions;
import app.simplecloud.api.presence.ProxyPresencePlayer;
import app.simplecloud.api.presence.ProxyPresencePlayerProvider;
import app.simplecloud.api.runtime.SimpleCloudRuntime;
import net.luckperms.api.LuckPermsProvider;
import net.md_5.bungee.api.connection.ProxiedPlayer;
import net.md_5.bungee.api.plugin.Plugin;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Locale;

public class BungeeCordApiProvider extends Plugin implements ProxyPresencePlayerProvider {

    private @Nullable CloudApiImpl cloudApi;
    private @Nullable PlayerCommandHandler playerCommandHandler;
    private @Nullable ProxyPresenceTracker proxyPresenceTracker;
    private @Nullable ProxyPresenceResponder proxyPresenceResponder;
    private LuckPermsSynchronizer luckPermsSynchronizer = LuckPermsSynchronizer.DISABLED;
    private @Nullable HeapUsageReporter heapUsageReporter;
    private @Nullable ProxyPlayerSessions playerSessions;

    @Override
    public void onEnable() {
        this.cloudApi = (CloudApiImpl) CloudApi.create();
        this.luckPermsSynchronizer = startLuckPermsSynchronizer(cloudApi);
        this.heapUsageReporter = new HeapUsageReporter(cloudApi);
        heapUsageReporter.start();
        String proxyName = SimpleCloudRuntime.findServerName().orElse("");
        PlayerSessionReporter playerSessionReporter = new PlayerSessionReporter(cloudApi);
        this.playerCommandHandler = new PlayerCommandHandler(cloudApi, new BungeeCordPlayers(getProxy()));
        this.proxyPresenceTracker = new ProxyPresenceTracker(proxyName);
        this.proxyPresenceResponder = new ProxyPresenceResponder(
                cloudApi.getNatsConnection(),
                cloudApi.getNetworkId(),
                SimpleCloudRuntime.findServerId().orElse(""),
                this);

        getLogger().info("SimpleCloud v3 API provider initialized!");
        this.playerSessions =
                new ProxyPlayerSessions(playerSessionReporter, proxyPresenceTracker, proxyName, luckPermsSynchronizer);
        getProxy().getPluginManager().registerListener(this, new PlayerConnectionListener(this, playerSessions));

        playerCommandHandler.start();
        proxyPresenceResponder.start();
    }

    @Override
    public void onDisable() {
        getLogger().info("SimpleCloud v3 API provider uninitialized!");
        luckPermsSynchronizer.stop();
        if (heapUsageReporter != null) {
            heapUsageReporter.stop();
        }
        if (proxyPresenceResponder != null) {
            proxyPresenceResponder.stop();
        }
        if (playerCommandHandler != null) {
            playerCommandHandler.stop();
        }
        if (playerSessions != null) {
            playerSessions.awaitPendingReports();
        }
        if (cloudApi != null) {
            cloudApi.close();
        }
    }

    private LuckPermsSynchronizer startLuckPermsSynchronizer(CloudApi cloudApi) {
        if (getProxy().getPluginManager().getPlugin("LuckPerms") == null) {
            return LuckPermsSynchronizer.DISABLED;
        }
        try {
            LuckPermsPrimaryGroupSynchronizer primaryGroupSynchronizer = new LuckPermsPrimaryGroupSynchronizer(
                    cloudApi,
                    LuckPermsProvider.get(),
                    this,
                    playerId -> getProxy().getPlayer(playerId) != null);
            primaryGroupSynchronizer.start();
            getLogger().info("LuckPerms primary group synchronization enabled");
            return primaryGroupSynchronizer;
        } catch (IllegalStateException exception) {
            getLogger()
                    .log(
                            java.util.logging.Level.WARNING,
                            "LuckPerms is present but its API is not available",
                            exception);
            return LuckPermsSynchronizer.DISABLED;
        }
    }

    @Override
    public List<ProxyPresencePlayer> getProxyPresencePlayers() {
        ProxyPresenceTracker tracker = proxyPresenceTracker;
        if (tracker == null) {
            return List.of();
        }
        return getProxy().getPlayers().stream()
                .map(player -> toPresencePlayer(tracker, player))
                .toList();
    }

    private ProxyPresencePlayer toPresencePlayer(ProxyPresenceTracker tracker, ProxiedPlayer player) {
        String connectedServerName =
                player.getServer() != null ? player.getServer().getInfo().getName() : "";
        Locale locale = player.getLocale();
        var pendingConnection = player.getPendingConnection();

        return tracker.createSnapshot(
                player.getUniqueId().toString(),
                player.getName(),
                player.getDisplayName(),
                connectedServerName,
                locale != null ? locale.toString() : "en_US",
                pendingConnection != null ? pendingConnection.getVersion() : 0,
                pendingConnection != null && pendingConnection.isOnlineMode());
    }
}
