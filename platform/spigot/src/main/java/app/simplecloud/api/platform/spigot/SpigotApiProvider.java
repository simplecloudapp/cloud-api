package app.simplecloud.api.platform.spigot;

import app.simplecloud.api.internal.integration.heap.StandaloneHeapUsageReporter;
import org.bukkit.plugin.java.JavaPlugin;

public class SpigotApiProvider extends JavaPlugin {

    private final StandaloneHeapUsageReporter heapUsageReporter = new StandaloneHeapUsageReporter();

    @Override
    public void onEnable() {
        heapUsageReporter.start();
    }

    @Override
    public void onDisable() {
        heapUsageReporter.stop();
    }
}
