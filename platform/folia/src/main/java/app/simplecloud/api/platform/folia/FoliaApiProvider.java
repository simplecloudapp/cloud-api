package app.simplecloud.api.platform.folia;

import app.simplecloud.api.CloudApiOptions;
import app.simplecloud.api.internal.CloudApiImpl;
import app.simplecloud.api.internal.integration.adventure.AdventureActionRunner;
import app.simplecloud.api.internal.integration.heap.HeapUsageReporter;
import app.simplecloud.api.internal.nats.NatsClient;
import app.simplecloud.api.runtime.SimpleCloudRuntime;
import org.bukkit.plugin.java.JavaPlugin;

public class FoliaApiProvider extends JavaPlugin {

    private CloudApiImpl cloudApi;
    private FoliaAdventureActionHandler adventureActionHandler;
    private HeapUsageReporter heapUsageReporter;

    @Override
    public void onEnable() {
        this.cloudApi = new CloudApiImpl(CloudApiOptions.DEFAULT);
        NatsClient natsClient = cloudApi.getNatsClient();
        String networkId = cloudApi.getNetworkId();
        String serverId = SimpleCloudRuntime.serverId();
        String groupName = SimpleCloudRuntime.groupName();

        AdventureActionRunner actionRunner = new AdventureActionRunner();
        getServer().getPluginManager().registerEvents(new PlayerQuitListener(actionRunner), this);
        this.adventureActionHandler = new FoliaAdventureActionHandler(
                this, natsClient, networkId, serverId, groupName, actionRunner
        );
        this.adventureActionHandler.start();
        this.heapUsageReporter = new HeapUsageReporter(natsClient, networkId, serverId);
        this.heapUsageReporter.start();

        getLogger().info("SimpleCloud v3 API provider initialized!");
    }

    @Override
    public void onDisable() {
        if (heapUsageReporter != null) {
            heapUsageReporter.stop();
        }
        if (adventureActionHandler != null) {
            adventureActionHandler.stop();
        }
        if (cloudApi != null) {
            cloudApi.close();
        }

        getLogger().info("SimpleCloud v3 API provider uninitialized!");
    }
}
