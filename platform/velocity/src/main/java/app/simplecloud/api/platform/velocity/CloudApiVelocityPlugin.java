package app.simplecloud.api.platform.velocity;

import app.simplecloud.api.CloudApiOptions;
import app.simplecloud.api.internal.CloudApiImpl;
import app.simplecloud.api.internal.CloudApiVersion;
import app.simplecloud.api.internal.integration.heap.HeapUsageReporter;
import app.simplecloud.api.internal.integration.player.PlayerRequestResponder;
import app.simplecloud.api.internal.integration.player.PlayerSessionReporter;
import app.simplecloud.api.internal.integration.player.PlayerSessions;
import app.simplecloud.api.internal.integration.presence.ProxyPresenceResponder;
import app.simplecloud.api.internal.nats.NatsClient;
import app.simplecloud.api.runtime.SimpleCloudRuntime;
import app.simplecloud.api.platform.shared.LuckPermsPrimaryGroupSynchronizer;
import app.simplecloud.api.platform.shared.LuckPermsSynchronizer;
import com.google.inject.Inject;
import com.velocitypowered.api.event.Subscribe;
import com.velocitypowered.api.event.proxy.ProxyInitializeEvent;
import com.velocitypowered.api.event.proxy.ProxyShutdownEvent;
import com.velocitypowered.api.plugin.Dependency;
import com.velocitypowered.api.plugin.Plugin;
import com.velocitypowered.api.proxy.ProxyServer;
import net.luckperms.api.LuckPermsProvider;
import org.slf4j.Logger;


@Plugin(
        id = "simplecloud-api",
        name = "SimpleCloud API",
        version = CloudApiVersion.CURRENT,
        authors = {"Fllip"},
        dependencies = {@Dependency(id = "luckperms", optional = true)}
)
public class CloudApiVelocityPlugin {

    private final Logger logger;
    private final ProxyServer proxyServer;
    private final CloudApiImpl cloudApi;
    private final String proxyName;
    private final PlayerSessionReporter playerSessionReporter;
    private final PlayerRequestResponder playerRequestResponder;
    private final PlayerSessions playerSessions;
    private final ProxyPresenceResponder proxyPresenceResponder;
    private final HeapUsageReporter heapUsageReporter;
    // Replaced while the proxy initializes, because LuckPerms only provides its API then.
    private LuckPermsSynchronizer luckPermsSynchronizer = LuckPermsSynchronizer.DISABLED;

    @Inject
    public CloudApiVelocityPlugin(
            Logger logger,
            ProxyServer proxyServer
    ) {
        this.logger = logger;
        this.proxyServer = proxyServer;
        this.cloudApi = new CloudApiImpl(CloudApiOptions.DEFAULT);
        NatsClient natsClient = cloudApi.getNatsClient();
        String networkId = cloudApi.getNetworkId();
        String serverId = SimpleCloudRuntime.serverId();
        this.proxyName = SimpleCloudRuntime.serverName();
        this.playerSessionReporter = new PlayerSessionReporter(natsClient, networkId, cloudApi.getExecutor());
        this.playerRequestResponder = new PlayerRequestResponder(
                natsClient, networkId, cloudApi.getExecutor(), new VelocityPlayers(proxyServer)
        );
        this.playerSessions = new PlayerSessions();
        this.proxyPresenceResponder = new ProxyPresenceResponder(
                natsClient, networkId, serverId, new VelocityPresencePlayers(proxyServer, proxyName, playerSessions)
        );
        this.heapUsageReporter = new HeapUsageReporter(natsClient, networkId, serverId);
    }

    @Subscribe
    public void onProxyInitialize(ProxyInitializeEvent event) {
        logger.info("SimpleCloud v3 API provider initialized!");
        this.luckPermsSynchronizer = startLuckPermsSynchronizer();
        proxyServer.getEventManager().register(this, new PlayerConnectionListener(
                playerSessionReporter,
                playerSessions,
                proxyName,
                luckPermsSynchronizer
        ));

        playerRequestResponder.start();
        proxyPresenceResponder.start();
        heapUsageReporter.start();
    }

    @Subscribe
    public void onProxyShutdown(ProxyShutdownEvent event) {
        logger.info("SimpleCloud v3 API provider uninitialized!");
        luckPermsSynchronizer.stop();
        heapUsageReporter.stop();
        proxyPresenceResponder.stop();
        playerRequestResponder.stop();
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
                    new VelocityPlayers(proxyServer),
                    logger::error
            );
            primaryGroupSynchronizer.start();
            logger.info("LuckPerms primary group synchronization enabled");
            return primaryGroupSynchronizer;
        } catch (IllegalStateException exception) {
            logger.warn("LuckPerms is present but its API is not available", exception);
            return LuckPermsSynchronizer.DISABLED;
        }
    }
}
