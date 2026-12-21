package app.simplecloud.api.platform.folia;

import app.simplecloud.api.CloudApiOptions;
import app.simplecloud.api.internal.PlatformClient;
import app.simplecloud.api.internal.integration.heap.HeapUsageReporter;
import app.simplecloud.api.internal.nats.NatsClient;
import app.simplecloud.api.runtime.SimpleCloudRuntime;
import org.bukkit.plugin.java.JavaPlugin;

public class FoliaApiProvider extends JavaPlugin {

    private PlatformClient client;
    private FoliaAdventureIntegration foliaAdventureIntegration;
    private HeapUsageReporter heapUsageReporter;

    @Override
    public void onEnable() {
        this.client = PlatformClient.open(CloudApiOptions.DEFAULT);
        NatsClient messaging = client.messaging();
        String networkId = client.api().getNetworkId();
        String serverId = SimpleCloudRuntime.serverId();
        String groupName = SimpleCloudRuntime.groupName();

        this.foliaAdventureIntegration = new FoliaAdventureIntegration(
                this, messaging, networkId, serverId, groupName != null ? groupName : serverId
        );
        this.foliaAdventureIntegration.start();
        this.heapUsageReporter = new HeapUsageReporter(messaging, networkId, serverId);
        this.heapUsageReporter.start();

        getLogger().info("SimpleCloud v3 API provider initialized!");
    }

    @Override
    public void onDisable() {
        if (heapUsageReporter != null) {
            heapUsageReporter.stop();
        }
        if (foliaAdventureIntegration != null) {
            foliaAdventureIntegration.stop();
        }
        if (client != null) {
            client.close();
        }

        getLogger().info("SimpleCloud v3 API provider uninitialized!");
    }
}
