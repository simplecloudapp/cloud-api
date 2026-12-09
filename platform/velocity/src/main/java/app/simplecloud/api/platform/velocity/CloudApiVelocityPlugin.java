package app.simplecloud.api.platform.velocity;

import app.simplecloud.api.CloudApi;
import app.simplecloud.api.internal.CloudApiImpl;
import app.simplecloud.api.internal.integration.heap.HeapUsageReporter;
import app.simplecloud.api.internal.integration.player.PlayerCommandHandler;
import app.simplecloud.api.internal.integration.player.PlayerSessionReporter;
import app.simplecloud.api.internal.integration.presence.ProxyPresenceResponder;
import app.simplecloud.api.internal.integration.presence.ProxyPresenceTracker;
import app.simplecloud.api.platform.shared.luckperms.LuckPermsPrimaryGroupSynchronizer;
import app.simplecloud.api.platform.shared.luckperms.LuckPermsSynchronizer;
import app.simplecloud.api.platform.shared.player.ProxyPlayerSessions;
import app.simplecloud.api.platform.velocity.player.PlayerConnectionListener;
import app.simplecloud.api.platform.velocity.player.VelocityPlayers;
import app.simplecloud.api.presence.ProxyPresencePlayer;
import app.simplecloud.api.presence.ProxyPresencePlayerProvider;
import app.simplecloud.api.runtime.SimpleCloudRuntime;
import com.google.inject.Inject;
import com.velocitypowered.api.event.Subscribe;
import com.velocitypowered.api.event.proxy.ProxyInitializeEvent;
import com.velocitypowered.api.event.proxy.ProxyShutdownEvent;
import com.velocitypowered.api.plugin.Dependency;
import com.velocitypowered.api.plugin.Plugin;
import com.velocitypowered.api.proxy.Player;
import com.velocitypowered.api.proxy.ProxyServer;
import net.luckperms.api.LuckPermsProvider;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;

import java.util.List;
import java.util.Locale;

@Plugin(
        id = "simplecloud-api",
        name = "SimpleCloud API",
        version = BuildConstants.VERSION,
        authors = {"Fllip"},
        dependencies = {@Dependency(id = "luckperms", optional = true)})
public class CloudApiVelocityPlugin implements ProxyPresencePlayerProvider {

    private final Logger logger;
    private final ProxyServer proxyServer;
    private final CloudApiImpl cloudApi;
    private final String proxyName;
    private final PlayerSessionReporter playerSessionReporter;
    private final PlayerCommandHandler playerCommandHandler;
    private final ProxyPresenceTracker proxyPresenceTracker;
    private final ProxyPresenceResponder proxyPresenceResponder;
    private final HeapUsageReporter heapUsageReporter;
    private LuckPermsSynchronizer luckPermsSynchronizer = LuckPermsSynchronizer.DISABLED;
    private @Nullable ProxyPlayerSessions playerSessions;

    @Inject
    public CloudApiVelocityPlugin(Logger logger, ProxyServer proxyServer) {
        this.logger = logger;
        this.proxyServer = proxyServer;
        this.cloudApi = (CloudApiImpl) CloudApi.create();
        this.proxyName = SimpleCloudRuntime.findServerName().orElse("");
        this.playerSessionReporter = new PlayerSessionReporter(cloudApi);
        this.playerCommandHandler = new PlayerCommandHandler(cloudApi, new VelocityPlayers(proxyServer));
        this.proxyPresenceTracker = new ProxyPresenceTracker(proxyName);
        this.proxyPresenceResponder = new ProxyPresenceResponder(
                cloudApi.getNatsConnection(),
                cloudApi.getNetworkId(),
                SimpleCloudRuntime.findServerId().orElse(""),
                this);
        this.heapUsageReporter = new HeapUsageReporter(cloudApi);
    }

    @Subscribe
    public void onProxyInitialize(ProxyInitializeEvent event) {
        logger.info("SimpleCloud v3 API provider initialized!");
        this.luckPermsSynchronizer = startLuckPermsSynchronizer();
        this.playerSessions =
                new ProxyPlayerSessions(playerSessionReporter, proxyPresenceTracker, proxyName, luckPermsSynchronizer);
        proxyServer.getEventManager().register(this, new PlayerConnectionListener(playerSessions));

        playerCommandHandler.start();
        proxyPresenceResponder.start();
        heapUsageReporter.start();
    }

    @Subscribe
    public void onProxyShutdown(ProxyShutdownEvent event) {
        logger.info("SimpleCloud v3 API provider uninitialized!");
        luckPermsSynchronizer.stop();
        heapUsageReporter.stop();
        proxyPresenceResponder.stop();
        playerCommandHandler.stop();
        if (playerSessions != null) {
            playerSessions.awaitPendingReports();
        }
        cloudApi.close();
    }

    private LuckPermsSynchronizer startLuckPermsSynchronizer() {
        if (!proxyServer.getPluginManager().isLoaded("luckperms")) {
            return LuckPermsSynchronizer.DISABLED;
        }
        try {
            LuckPermsPrimaryGroupSynchronizer primaryGroupSynchronizer = new LuckPermsPrimaryGroupSynchronizer(
                    cloudApi,
                    LuckPermsProvider.get(),
                    this,
                    playerId -> proxyServer.getPlayer(playerId).isPresent());
            primaryGroupSynchronizer.start();
            logger.info("LuckPerms primary group synchronization enabled");
            return primaryGroupSynchronizer;
        } catch (IllegalStateException exception) {
            logger.warn("LuckPerms is present but its API is not available", exception);
            return LuckPermsSynchronizer.DISABLED;
        }
    }

    @Override
    public List<ProxyPresencePlayer> getProxyPresencePlayers() {
        return proxyServer.getAllPlayers().stream().map(this::toPresencePlayer).toList();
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
                player.isOnlineMode());
    }
}
