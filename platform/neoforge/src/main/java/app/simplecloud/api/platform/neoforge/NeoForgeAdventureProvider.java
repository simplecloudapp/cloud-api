package app.simplecloud.api.platform.neoforge;

import app.simplecloud.api.CloudApi;
import app.simplecloud.api.internal.CloudApiImpl;
import app.simplecloud.api.internal.integration.adventure.AdventureIntegration;
import app.simplecloud.api.internal.integration.heap.HeapUsageReporter;
import app.simplecloud.api.runtime.SimpleCloudRuntime;
import net.minecraft.server.MinecraftServer;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import org.jetbrains.annotations.Nullable;

final class NeoForgeAdventureProvider {

    private @Nullable CloudApiImpl cloudApi;
    private @Nullable AdventureIntegration adventureIntegration;
    private @Nullable HeapUsageReporter heapUsageReporter;

    void register() {
        NeoForge.EVENT_BUS.addListener(this::onServerStarted);
        NeoForge.EVENT_BUS.addListener(this::onServerStopping);
        NeoForge.EVENT_BUS.addListener(this::onPlayerLoggedIn);
        NeoForge.EVENT_BUS.addListener(this::onPlayerLoggedOut);
    }

    private void onServerStarted(ServerStartedEvent event) {
        MinecraftServer server = event.getServer();
        CloudApiImpl api = (CloudApiImpl) CloudApi.create();
        this.cloudApi = api;

        String serverId = SimpleCloudRuntime.findServerId().orElse("");
        String groupName = SimpleCloudRuntime.findGroupName().orElse(serverId);
        AdventureIntegration adventure =
                new AdventureIntegration(api, new NeoForgePlayerAudiences(server), serverId, groupName);
        this.adventureIntegration = adventure;
        adventure.start();
        server.getPlayerList().getPlayers().forEach(player -> adventure.trackPlayer(player.getUUID()));

        HeapUsageReporter reporter = new HeapUsageReporter(api);
        this.heapUsageReporter = reporter;
        reporter.start();
    }

    private void onServerStopping(ServerStoppingEvent event) {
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

    private void onPlayerLoggedIn(PlayerEvent.PlayerLoggedInEvent event) {
        if (adventureIntegration != null) {
            adventureIntegration.trackPlayer(event.getEntity().getUUID());
        }
    }

    private void onPlayerLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        if (adventureIntegration != null) {
            adventureIntegration.forgetPlayer(event.getEntity().getUUID());
        }
    }
}
