package app.simplecloud.api.platform.bungeecord;

import app.simplecloud.api.CloudApiOptions;
import app.simplecloud.api.internal.CloudApiImpl;
import app.simplecloud.api.internal.integration.heap.HeapUsageReporter;
import app.simplecloud.api.internal.integration.player.PlayerRequestResponder;
import app.simplecloud.api.internal.integration.player.PlayerSessionReporter;
import app.simplecloud.api.internal.integration.presence.ProxyPresenceResponder;
import app.simplecloud.api.internal.integration.presence.ProxyPresenceTracker;
import app.simplecloud.api.internal.nats.NatsClient;
import app.simplecloud.api.runtime.SimpleCloudRuntime;
import app.simplecloud.api.platform.shared.LuckPermsPrimaryGroupSynchronizer;
import app.simplecloud.api.platform.shared.LuckPermsSynchronizer;
import net.kyori.adventure.platform.bungeecord.BungeeAudiences;
import net.md_5.bungee.api.plugin.Plugin;
import net.luckperms.api.LuckPermsProvider;


public class BungeeCordApiProvider extends Plugin {

    private CloudApiImpl cloudApi;
    private String proxyName;
    private PlayerSessionReporter playerSessionReporter;
    private PlayerRequestResponder playerRequestResponder;
    private ProxyPresenceTracker proxyPresenceTracker;
    private ProxyPresenceResponder proxyPresenceResponder;
    private LuckPermsSynchronizer luckPermsSynchronizer;
    private HeapUsageReporter heapUsageReporter;

    private BungeeAudiences bungeeAudiences;

    @Override
    public void onEnable() {
        this.cloudApi = new CloudApiImpl(CloudApiOptions.DEFAULT);
        NatsClient natsClient = cloudApi.getNatsClient();
        String networkId = cloudApi.getNetworkId();
        String serverId = SimpleCloudRuntime.serverId();

        // Started first, so that onDisable() can stop it even if a later step here fails.
        this.luckPermsSynchronizer = startLuckPermsSynchronizer();
        this.heapUsageReporter = new HeapUsageReporter(natsClient, networkId, serverId);
        heapUsageReporter.start();
        this.proxyName = SimpleCloudRuntime.serverName();
        this.playerSessionReporter = new PlayerSessionReporter(natsClient, networkId, cloudApi.getExecutor());
        this.playerRequestResponder = new PlayerRequestResponder(
                natsClient, networkId, cloudApi.getExecutor(), new BungeeCordPlayers(getProxy())
        );
        this.proxyPresenceTracker = new ProxyPresenceTracker(proxyName);
        this.proxyPresenceResponder = new ProxyPresenceResponder(
                natsClient, networkId, serverId, new BungeeCordPresencePlayers(getProxy(), proxyPresenceTracker)
        );

        this.bungeeAudiences = BungeeAudiences.create(this);

        getLogger().info("SimpleCloud v3 API provider initialized!");
        getProxy().getPluginManager().registerListener(this, new PlayerConnectionListener(
                this,
                playerSessionReporter,
                proxyPresenceTracker,
                proxyName,
                luckPermsSynchronizer
        ));

        playerRequestResponder.start();
        proxyPresenceResponder.start();
    }

    @Override
    public void onDisable() {
        getLogger().info("SimpleCloud v3 API provider uninitialized!");
        luckPermsSynchronizer.stop();
        heapUsageReporter.stop();
        proxyPresenceResponder.stop();
        playerRequestResponder.stop();

        if (bungeeAudiences != null) {
            bungeeAudiences.close();
        }
        cloudApi.close();
    }

    private LuckPermsSynchronizer startLuckPermsSynchronizer() {
        if (getProxy().getPluginManager().getPlugin("LuckPerms") == null) {
            return LuckPermsSynchronizer.DISABLED;
        }
        try {
            LuckPermsPrimaryGroupSynchronizer primaryGroupSynchronizer = new LuckPermsPrimaryGroupSynchronizer(
                    cloudApi,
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
}
