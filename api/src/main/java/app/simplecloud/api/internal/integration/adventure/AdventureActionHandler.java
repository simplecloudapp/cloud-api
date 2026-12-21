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

/**
 * Adventure integration for server plugins.
 * Handles adventure actions (messages, titles, sounds, boss bars) from remote sources.
 */
public class AdventureActionHandler {

    private final NatsClient nats;
    private final String networkId;
    private final PlayerAudiences playerAudiences;
    private final String serverId;
    private final String groupName;

    private final Map<String, BossBar> activeBossBars = new ConcurrentHashMap<>();

    private NatsDispatcher dispatcher;

    /**
     * Creates an integration for actions sent to a player on this server, to this server, or to its group.
     */
    public AdventureActionHandler(
            NatsClient nats, String networkId, PlayerAudiences playerAudiences, String serverId, String groupName
    ) {
        this.nats = nats;
        this.networkId = networkId;
        this.playerAudiences = playerAudiences;
        this.serverId = serverId;
        this.groupName = groupName;
    }

    /**
     * Starts listening for adventure actions.
     */
    public synchronized void start() {
        if (dispatcher != null) {
            return;
        }

        dispatcher = nats.openDispatcher();

        String playerPrefix = networkId + ".adventure.player.*.";
        AdventureActions.subscribeAll(dispatcher, playerPrefix, this::handlePlayerMessage);

        String serverPrefix = networkId + ".adventure.server." + serverId + ".";
        AdventureActions.subscribeAll(dispatcher, serverPrefix, this::handleBroadcastMessage);

        String groupPrefix = networkId + ".adventure.group." + groupName + ".";
        AdventureActions.subscribeAll(dispatcher, groupPrefix, this::handleBroadcastMessage);
    }

    /**
     * Stops listening for adventure actions.
     */
    public synchronized void stop() {
        if (dispatcher != null) {
            dispatcher.close();
            dispatcher = null;
        }
    }

    private void handlePlayerMessage(Message msg) {
        Optional<Audience> player = findAddressedPlayer(msg.getSubject());
        // Every server receives player actions; only the server holding the player runs them.
        if (player.isEmpty()) return;

        String action = AdventureActions.extractAction(msg.getSubject());
        executeAction(action, msg.getData(), player.get());
    }

    private void handleBroadcastMessage(Message msg) {
        String action = AdventureActions.extractAction(msg.getSubject());
        executeAction(action, msg.getData(), playerAudiences.allPlayers());
    }

    private Optional<Audience> findAddressedPlayer(String subject) {
        // Subject pattern: {networkId}.adventure.player.{uuid}.{action}
        String[] parts = subject.split("\\.");
        String playerToken = parts[parts.length - 2];
        try {
            UUID playerId = UUID.fromString(playerToken);
            return playerAudiences.findPlayer(playerId);
        } catch (IllegalArgumentException e) {
            return Optional.empty();
        }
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
