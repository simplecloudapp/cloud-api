package app.simplecloud.api.provider.paper;

import app.simplecloud.api.internal.integration.adventure.AdventureActionRunner;
import app.simplecloud.api.internal.integration.adventure.AdventureSubjects;
import app.simplecloud.api.internal.nats.NatsClient;
import app.simplecloud.api.internal.nats.NatsDispatcher;
import io.nats.client.Message;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.util.Optional;
import java.util.UUID;

/** Runs the adventure actions that other servers and proxies send to the players on this server. */
final class PaperAdventureActionHandler {

    private final NatsClient natsClient;
    private final String networkId;
    private final String serverId;
    private final String groupName;
    private final AdventureActionRunner actionRunner;

    private NatsDispatcher dispatcher;

    PaperAdventureActionHandler(
            NatsClient natsClient,
            String networkId,
            String serverId,
            String groupName,
            AdventureActionRunner actionRunner
    ) {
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
        Optional<Player> player = playerId.map(Bukkit::getPlayer);
        // Every server receives player actions; only the server holding the player runs them.
        if (player.isEmpty()) return;

        String action = AdventureSubjects.extractAction(msg.getSubject());
        actionRunner.run(action, msg.getData(), player.get().getUniqueId(), player.get());
    }

    private void handleMessageForAllPlayers(Message msg) {
        String action = AdventureSubjects.extractAction(msg.getSubject());
        for (Player player : Bukkit.getOnlinePlayers()) {
            actionRunner.run(action, msg.getData(), player.getUniqueId(), player);
        }
    }
}
