package app.simplecloud.api.platform.fabric;

import app.simplecloud.api.internal.integration.heap.StandaloneHeapUsageReporter;
import net.fabricmc.api.DedicatedServerModInitializer;
import net.fabricmc.loader.api.FabricLoader;

import java.util.List;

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
