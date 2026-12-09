package app.simplecloud.api.platform.bungeecord.player;

import app.simplecloud.api.internal.integration.player.ProxyPlayer;
import app.simplecloud.api.player.CloudPlayer;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.gson.GsonComponentSerializer;
import net.md_5.bungee.api.ProxyServer;
import net.md_5.bungee.api.config.ServerInfo;
import net.md_5.bungee.api.connection.ProxiedPlayer;
import net.md_5.bungee.api.connection.Server;
import net.md_5.bungee.chat.ComponentSerializer;

import java.util.concurrent.CompletableFuture;

final class BungeeCordPlayer implements ProxyPlayer {

    private final ProxyServer proxy;
    private final ProxiedPlayer player;

    BungeeCordPlayer(ProxyServer proxy, ProxiedPlayer player) {
        this.proxy = proxy;
        this.player = player;
    }

    @Override
    public void kick(Component reason) {
        player.disconnect(
                ComponentSerializer.deserialize(GsonComponentSerializer.gson().serialize(reason)));
    }

    @Override
    public CompletableFuture<CloudPlayer.ConnectResult> connect(String proxyServerName) {
        ServerInfo serverInfo = proxy.getServerInfo(proxyServerName);
        if (serverInfo == null) {
            return CompletableFuture.completedFuture(CloudPlayer.ConnectResult.SERVER_NOT_FOUND);
        }
        return connectTo(serverInfo);
    }

    private CompletableFuture<CloudPlayer.ConnectResult> connectTo(ServerInfo serverInfo) {
        if (isConnectedTo(serverInfo)) {
            return CompletableFuture.completedFuture(CloudPlayer.ConnectResult.ALREADY_CONNECTED);
        }

        CompletableFuture<CloudPlayer.ConnectResult> future = new CompletableFuture<>();
        player.connect(serverInfo, (success, error) -> {
            if (success) {
                future.complete(CloudPlayer.ConnectResult.SUCCESS);
            } else {
                future.complete(CloudPlayer.ConnectResult.CONNECTION_FAILED);
            }
        });
        return future;
    }

    private boolean isConnectedTo(ServerInfo serverInfo) {
        Server currentServer = player.getServer();
        if (currentServer == null) {
            return false;
        }
        String currentServerName = currentServer.getInfo().getName();
        return currentServerName.equals(serverInfo.getName());
    }
}
