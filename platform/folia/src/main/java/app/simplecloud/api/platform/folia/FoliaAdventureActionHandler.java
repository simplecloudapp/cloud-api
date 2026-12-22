package app.simplecloud.api.platform.folia;

import app.simplecloud.api.internal.integration.adventure.AdventureActionRunner;
import app.simplecloud.api.internal.integration.adventure.AdventureSubjects;
import app.simplecloud.api.internal.nats.NatsClient;
import app.simplecloud.api.internal.nats.NatsDispatcher;
import io.nats.client.Message;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Runs the adventure actions that other servers and proxies send to the players on this server. Folia has no
 * main thread, so each action runs on the thread of its player.
 */
public final class FoliaAdventureActionHandler {

    private final JavaPlugin plugin;
    private final NatsClient natsClient;
    private final String networkId;
    private final String serverId;
    private final String groupName;
    private final AdventureActionRunner actionRunner;

    private NatsDispatcher dispatcher;

    public FoliaAdventureActionHandler(
            JavaPlugin plugin,
            NatsClient natsClient,
            String networkId,
            String serverId,
            String groupName,
            AdventureActionRunner actionRunner
    ) {
        this.plugin = plugin;
        this.natsClient = natsClient;
        this.networkId = networkId;
        this.serverId = serverId;
        this.groupName = groupName;
        this.actionRunner = actionRunner;
    }

    public synchronized void start() {
        if (dispatcher != null) {
            return;
        }

        dispatcher = natsClient.openDispatcher();
        AdventureSubjects.subscribeToPlayers(dispatcher, networkId, this::handleMessageForPlayer);
        AdventureSubjects.subscribeToServer(dispatcher, networkId, serverId, this::handleMessageForAllPlayers);
        AdventureSubjects.subscribeToGroup(dispatcher, networkId, groupName, this::handleMessageForAllPlayers);
    }

    public synchronized void stop() {
        if (dispatcher != null) {
            dispatcher.close();
            dispatcher = null;
        }
    }

    private void handleMessageForPlayer(Message msg) {
        Optional<UUID> playerId = AdventureSubjects.extractPlayerId(msg.getSubject());
        if (playerId.isEmpty()) {
            return;
        }

        String action = AdventureSubjects.extractAction(msg.getSubject());
        scheduleForPlayer(playerId.get(), action, msg.getData());
    }

    private void handleMessageForAllPlayers(Message msg) {
        String action = AdventureSubjects.extractAction(msg.getSubject());
        scheduleForAllPlayers(action, msg.getData());
    }

    private void scheduleForPlayer(UUID playerId, String action, byte[] data) {
        Bukkit.getGlobalRegionScheduler().execute(plugin, () -> {
            Player player = Bukkit.getPlayer(playerId);
            if (player == null || !player.isOnline()) {
                return;
            }
            runOnPlayerThread(player, action, data);
        });
    }

    private void scheduleForAllPlayers(String action, byte[] data) {
        Bukkit.getGlobalRegionScheduler().execute(plugin, () -> {
            List<Player> players = List.copyOf(Bukkit.getOnlinePlayers());
            for (Player player : players) {
                runOnPlayerThread(player, action, data);
            }
        });
    }

    private void runOnPlayerThread(Player player, String action, byte[] data) {
        player.getScheduler().run(
                plugin,
                task -> actionRunner.run(action, data, player.getUniqueId(), player),
                null
        );
    }
}
