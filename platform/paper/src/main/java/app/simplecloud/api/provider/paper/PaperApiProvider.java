package app.simplecloud.api.provider.paper;

import app.simplecloud.api.CloudApiOptions;
import app.simplecloud.api.internal.PlatformClient;
import app.simplecloud.api.internal.integration.adventure.AdventureIntegration;
import app.simplecloud.api.internal.integration.heap.HeapUsageReporter;
import app.simplecloud.api.internal.nats.NatsClient;
import app.simplecloud.api.runtime.SimpleCloudRuntime;
import org.bukkit.plugin.java.JavaPlugin;

public class PaperApiProvider extends JavaPlugin {

    private PlatformClient client;
    private AdventureIntegration adventureIntegration;
    private HeapUsageReporter heapUsageReporter;

    @Override
    public void onEnable() {
        this.client = PlatformClient.open(CloudApiOptions.DEFAULT);
        NatsClient messaging = client.messaging();
        String networkId = client.api().getNetworkId();
        String serverId = SimpleCloudRuntime.serverId();
        String groupName = SimpleCloudRuntime.groupName();

        this.adventureIntegration = new AdventureIntegration(
                messaging,
                networkId,
                new PaperPlayerAudiences(),
                serverId,
                groupName != null ? groupName : serverId
        );
        adventureIntegration.start();

        this.heapUsageReporter = new HeapUsageReporter(messaging, networkId, serverId);
        heapUsageReporter.start();

        getLogger().info("SimpleCloud v3 API provider initialized!");
    }

    @Override
    public void onDisable() {
        if (heapUsageReporter != null) {
            heapUsageReporter.stop();
        }
        if (adventureIntegration != null) {
            adventureIntegration.stop();
        }
        if (client != null) {
            client.close();
        }
        getLogger().info("SimpleCloud v3 API provider uninitialized!");
    }
}
