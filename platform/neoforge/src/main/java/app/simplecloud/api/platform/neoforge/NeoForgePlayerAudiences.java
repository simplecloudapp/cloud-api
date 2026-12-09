package app.simplecloud.api.platform.neoforge;

import app.simplecloud.api.internal.integration.adventure.PlayerAudiences;
import net.kyori.adventure.audience.Audience;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.List;
import java.util.UUID;

final class NeoForgePlayerAudiences implements PlayerAudiences {

    private final MinecraftServer server;

    NeoForgePlayerAudiences(MinecraftServer server) {
        this.server = server;
    }

    @Override
    public void runForPlayer(UUID playerId, PlayerAction action) {
        server.execute(() -> {
            ServerPlayer player = server.getPlayerList().getPlayer(playerId);
            if (player != null) {
                action.run(playerId, (Audience) player);
            }
        });
    }

    @Override
    public void runForAllPlayers(PlayerAction action) {
        server.execute(() -> {
            for (ServerPlayer player : List.copyOf(server.getPlayerList().getPlayers())) {
                action.run(player.getUUID(), (Audience) player);
            }
        });
    }
}
