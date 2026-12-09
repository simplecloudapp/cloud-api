package app.simplecloud.api.platform.fabric;

import app.simplecloud.api.CloudApi;
import app.simplecloud.api.internal.CloudApiImpl;
import app.simplecloud.api.internal.integration.adventure.AdventureIntegration;
import app.simplecloud.api.internal.integration.heap.HeapUsageReporter;
import app.simplecloud.api.runtime.SimpleCloudRuntime;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import org.jetbrains.annotations.Nullable;

final class FabricAdventureProvider {

    private @Nullable CloudApiImpl cloudApi;
    private @Nullable AdventureIntegration adventureIntegration;
    private @Nullable HeapUsageReporter heapUsageReporter;

    void register() {
        ServerLifecycleEvents.SERVER_STARTED.register(this::start);
        ServerLifecycleEvents.SERVER_STOPPING.register(server -> stop());
        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> trackPlayer(handler.getPlayer()));
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> forgetPlayer(handler.getPlayer()));
    }

    private void start(MinecraftServer server) {
        CloudApiImpl api = (CloudApiImpl) CloudApi.create();
        this.cloudApi = api;

        String serverId = SimpleCloudRuntime.findServerId().orElse("");
        String groupName = SimpleCloudRuntime.findGroupName().orElse(serverId);
        AdventureIntegration adventure =
                new AdventureIntegration(api, new FabricPlayerAudiences(server), serverId, groupName);
        this.adventureIntegration = adventure;
        adventure.start();
        server.getPlayerList().getPlayers().forEach(player -> adventure.trackPlayer(player.getUUID()));

        HeapUsageReporter reporter = new HeapUsageReporter(api);
        this.heapUsageReporter = reporter;
        reporter.start();
    }

    private void stop() {
        if (heapUsageReporter != null) {
            heapUsageReporter.stop();
        }
        if (adventureIntegration != null) {
            adventureIntegration.stop();
        }
        if (cloudApi != null) {
            cloudApi.close();
        }
    }

    private void trackPlayer(ServerPlayer player) {
        if (adventureIntegration != null) {
            adventureIntegration.trackPlayer(player.getUUID());
        }
    }

    private void forgetPlayer(ServerPlayer player) {
        if (adventureIntegration != null) {
            adventureIntegration.forgetPlayer(player.getUUID());
        }
    }
}
