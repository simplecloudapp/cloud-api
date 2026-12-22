package app.simplecloud.api.internal.integration.adventure;

import app.simplecloud.api.internal.integration.adventure.AdventureDecoder.IdentifiedBossBar;
import app.simplecloud.api.internal.nats.NatsClient;
import app.simplecloud.api.internal.nats.NatsDispatcher;
import io.nats.client.Message;
import net.kyori.adventure.audience.Audience;
import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.title.Title;
import net.kyori.adventure.title.TitlePart;

import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Runs the adventure actions that other servers and proxies send to the players on this server. */
public class AdventureActionHandler {

    private final NatsClient natsClient;
    private final String networkId;
    private final PlayerAudiences playerAudiences;
    private final String serverId;
    private final String groupName;

    private final Map<String, BossBar> activeBossBars = new ConcurrentHashMap<>();

    private NatsDispatcher dispatcher;

    public AdventureActionHandler(
            NatsClient natsClient, String networkId, PlayerAudiences playerAudiences, String serverId, String groupName
    ) {
        this.natsClient = natsClient;
        this.networkId = networkId;
        this.playerAudiences = playerAudiences;
        this.serverId = serverId;
        this.groupName = groupName;
    }

    public synchronized void start() {
        if (dispatcher != null) {
            return;
        }

        dispatcher = natsClient.openDispatcher();
        AdventureActions.subscribeToPlayers(dispatcher, networkId, this::handlePlayerMessage);
        AdventureActions.subscribeToServer(dispatcher, networkId, serverId, this::handleBroadcastMessage);
        AdventureActions.subscribeToGroup(dispatcher, networkId, groupName, this::handleBroadcastMessage);
    }

    public synchronized void stop() {
        if (dispatcher != null) {
            dispatcher.close();
            dispatcher = null;
        }
    }

    private void handlePlayerMessage(Message msg) {
        Optional<UUID> playerId = AdventureActions.extractPlayerId(msg.getSubject());
        Optional<Audience> player = playerId.flatMap(playerAudiences::findPlayer);
        // Every server receives player actions; only the server holding the player runs them.
        if (player.isEmpty()) return;

        String action = AdventureActions.extractAction(msg.getSubject());
        executeAction(action, msg.getData(), player.get());
    }

    private void handleBroadcastMessage(Message msg) {
        String action = AdventureActions.extractAction(msg.getSubject());
        executeAction(action, msg.getData(), playerAudiences.allPlayers());
    }

    private void executeAction(String action, byte[] data, Audience audience) {
        try {
            switch (action) {
                case "title" -> {
                    Component title = AdventureDecoder.decodeTitle(data);
                    audience.sendTitlePart(TitlePart.TITLE, title);
                }
                case "subtitle" -> {
                    Component subtitle = AdventureDecoder.decodeSubtitle(data);
                    audience.sendTitlePart(TitlePart.SUBTITLE, subtitle);
                }
                case "title-times" -> {
                    Title.Times times = AdventureDecoder.decodeTitleTimes(data);
                    audience.sendTitlePart(TitlePart.TIMES, times);
                }
                case "bossbar" -> {
                    IdentifiedBossBar bossBar = AdventureDecoder.decodeBossBar(data);
                    replaceBossBar(audience, bossBar);
                }
                case "bossbar-remove" -> {
                    String bossBarId = AdventureDecoder.decodeRemovedBossBarId(data);
                    removeBossBar(audience, bossBarId);
                }
                default -> AdventureActions.executeCommonAction(action, data, audience);
            }
        } catch (Exception ignored) {
        }
    }

    private void replaceBossBar(Audience audience, IdentifiedBossBar identifiedBossBar) {
        BossBar bossBar = identifiedBossBar.bossBar();
        BossBar oldBossBar = activeBossBars.put(identifiedBossBar.id(), bossBar);
        if (oldBossBar != null) {
            audience.hideBossBar(oldBossBar);
        }
        audience.showBossBar(bossBar);
    }

    private void removeBossBar(Audience audience, String bossBarId) {
        BossBar bossBar = activeBossBars.remove(bossBarId);
        if (bossBar != null) {
            audience.hideBossBar(bossBar);
        }
    }
}
