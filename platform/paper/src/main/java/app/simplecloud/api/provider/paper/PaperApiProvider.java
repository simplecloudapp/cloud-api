package app.simplecloud.api.provider.paper;

import app.simplecloud.api.CloudApiOptions;
import app.simplecloud.api.internal.PlatformClient;
import app.simplecloud.api.internal.integration.adventure.AdventureActionHandler;
import app.simplecloud.api.internal.integration.heap.HeapUsageReporter;
import app.simplecloud.api.internal.nats.NatsClient;
import app.simplecloud.api.runtime.SimpleCloudRuntime;
import org.bukkit.plugin.java.JavaPlugin;

public class PaperApiProvider extends JavaPlugin {

    private PlatformClient client;
    private AdventureActionHandler adventureActionHandler;
    private HeapUsageReporter heapUsageReporter;

    @Override
    public void onEnable() {
        this.client = PlatformClient.open(CloudApiOptions.DEFAULT);
        NatsClient natsClient = client.getNatsClient();
        String networkId = client.getApi().getNetworkId();
        String serverId = SimpleCloudRuntime.serverId();
        String groupName = SimpleCloudRuntime.groupName();

        this.adventureActionHandler = new AdventureActionHandler(
                natsClient,
                networkId,
                new PaperPlayerAudiences(),
                serverId,
                groupName
        );
        adventureActionHandler.start();

        this.heapUsageReporter = new HeapUsageReporter(natsClient, networkId, serverId);
        heapUsageReporter.start();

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
        if (client != null) {
            client.close();
        }
        getLogger().info("SimpleCloud v3 API provider uninitialized!");
    }
}
