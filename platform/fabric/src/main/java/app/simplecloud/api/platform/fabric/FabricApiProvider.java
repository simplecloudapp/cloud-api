package app.simplecloud.api.platform.fabric;

import app.simplecloud.api.internal.integration.heap.StandaloneHeapUsageReporter;
import java.util.List;
import net.fabricmc.api.DedicatedServerModInitializer;
import net.fabricmc.loader.api.FabricLoader;

/**
 * Starts the adventure integration if adventure-platform-fabric and the Fabric API are installed. Otherwise it only
 * reports the heap usage of this server until the JVM exits, because Fabric Loader has no server stop event without
 * the Fabric API.
 */
public final class FabricApiProvider implements DedicatedServerModInitializer {

    private static final List<String> ADVENTURE_MODS =
            List.of("adventure-platform-fabric", "fabric-lifecycle-events-v1", "fabric-networking-api-v1");

    @Override
    public void onInitializeServer() {
        FabricLoader loader = FabricLoader.getInstance();
        if (ADVENTURE_MODS.stream().allMatch(loader::isModLoaded)) {
            new FabricAdventureProvider().register();
            return;
        }
        StandaloneHeapUsageReporter heapUsageReporter = new StandaloneHeapUsageReporter();
        heapUsageReporter.start();
    }
}
