package app.simplecloud.api.provider.paper;

import app.simplecloud.api.CloudApi;
import app.simplecloud.api.internal.CloudApiImpl;
import app.simplecloud.api.internal.integration.adventure.AdventureIntegration;
import app.simplecloud.api.internal.integration.heap.HeapUsageReporter;
import app.simplecloud.api.provider.paper.player.PlayerConnectionListener;
import app.simplecloud.api.runtime.SimpleCloudRuntime;
import org.bukkit.Bukkit;
import org.bukkit.plugin.java.JavaPlugin;
import org.jetbrains.annotations.Nullable;

public class PaperApiProvider extends JavaPlugin {

    private @Nullable CloudApiImpl cloudApi;
    private @Nullable AdventureIntegration adventureIntegration;
    private @Nullable HeapUsageReporter heapUsageReporter;

    @Override
    public void onEnable() {
        this.cloudApi = (CloudApiImpl) CloudApi.create();

        String serverId = SimpleCloudRuntime.findServerId().orElse("");
        String groupName = SimpleCloudRuntime.findGroupName().orElse(serverId);

        AdventureIntegration adventure =
                new AdventureIntegration(cloudApi, new PaperPlayerAudiences(this), serverId, groupName);
        this.adventureIntegration = adventure;
        adventure.start();
        Bukkit.getOnlinePlayers().forEach(player -> adventure.trackPlayer(player.getUniqueId()));
        Bukkit.getPluginManager().registerEvents(new PlayerConnectionListener(adventure), this);

        this.heapUsageReporter = new HeapUsageReporter(cloudApi);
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
        if (cloudApi != null) {
            cloudApi.close();
        }
        getLogger().info("SimpleCloud v3 API provider uninitialized!");
    }
}
