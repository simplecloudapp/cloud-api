package app.simplecloud.api.platform.folia;

import app.simplecloud.api.internal.integration.adventure.AdventureActions;
import app.simplecloud.api.internal.integration.adventure.AdventureDecoder;
import app.simplecloud.api.internal.integration.adventure.AdventureDecoder.IdentifiedBossBar;
import app.simplecloud.api.internal.nats.NatsClient;
import app.simplecloud.api.internal.nats.NatsDispatcher;
import io.nats.client.Message;
import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

public final class FoliaAdventureActionHandler {

    private final JavaPlugin plugin;
    private final NatsClient nats;
    private final String networkId;
    private final String serverId;
    private final String groupName;
    private final Map<String, Map<UUID, BossBar>> activeBossBars = new ConcurrentHashMap<>();

    private NatsDispatcher dispatcher;

    public FoliaAdventureActionHandler(
            JavaPlugin plugin, NatsClient nats, String networkId, String serverId, String groupName
    ) {
        this.plugin = plugin;
        this.nats = nats;
        this.networkId = networkId;
        this.serverId = serverId;
        this.groupName = groupName;
    }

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

    public synchronized void stop() {
        if (dispatcher != null) {
            dispatcher.close();
            dispatcher = null;
        }
        activeBossBars.clear();
    }

    private void handlePlayerMessage(Message msg) {
        UUID playerId = extractPlayerId(msg.getSubject());
        if (playerId == null) {
            return;
        }

        String action = AdventureActions.extractAction(msg.getSubject());
        scheduleForPlayer(playerId, player -> executeAction(action, msg.getData(), player));
    }

    private void handleBroadcastMessage(Message msg) {
        String action = AdventureActions.extractAction(msg.getSubject());
        scheduleForAllPlayers(player -> executeAction(action, msg.getData(), player));
    }

    private void scheduleForPlayer(UUID playerId, Consumer<Player> action) {
        Bukkit.getGlobalRegionScheduler().execute(plugin, () -> {
            Player player = Bukkit.getPlayer(playerId);
            if (player == null || !player.isOnline()) {
                return;
            }
            player.getScheduler().run(plugin, task -> action.accept(player), null);
        });
    }

    private void scheduleForAllPlayers(Consumer<Player> action) {
        Bukkit.getGlobalRegionScheduler().execute(plugin, () -> {
            List<Player> players = List.copyOf(Bukkit.getOnlinePlayers());
            for (Player player : players) {
                player.getScheduler().run(plugin, task -> action.accept(player), null);
            }
        });
    }

    private UUID extractPlayerId(String subject) {
        String[] parts = subject.split("\\.");
        if (parts.length < 5 || !"player".equals(parts[2])) {
            return null;
        }

        try {
            return UUID.fromString(parts[3]);
        } catch (IllegalArgumentException ignored) {
            return null;
        }
    }

    private void executeAction(String action, byte[] data, Player player) {
        try {
            switch (action) {
                // Unlike on Paper, each title action shows a whole title. It clears the parts it does not carry.
                case "title" -> {
                    Component title = AdventureDecoder.decodeTitle(data);
                    player.showTitle(Title.title(title, Component.empty()));
                }
                case "subtitle" -> {
                    Component subtitle = AdventureDecoder.decodeSubtitle(data);
                    player.showTitle(Title.title(Component.empty(), subtitle));
                }
                case "title-times" -> {
                    Title.Times times = AdventureDecoder.decodeTitleTimes(data);
                    player.showTitle(Title.title(Component.empty(), Component.empty(), times));
                }
                case "bossbar" -> {
                    IdentifiedBossBar bossBar = AdventureDecoder.decodeBossBar(data);
                    replaceBossBar(player, bossBar);
                }
                case "bossbar-remove" -> {
                    String bossBarId = AdventureDecoder.decodeRemovedBossBarId(data);
                    removeBossBar(player, bossBarId);
                }
                default -> AdventureActions.executeCommonAction(action, data, player);
            }
        } catch (Exception ignored) {
        }
    }

    private void replaceBossBar(Player player, IdentifiedBossBar identifiedBossBar) {
        BossBar bossBar = identifiedBossBar.bossBar();
        Map<UUID, BossBar> perPlayerBossBars = activeBossBars.computeIfAbsent(
                identifiedBossBar.id(), ignored -> new ConcurrentHashMap<>());
        BossBar oldBossBar = perPlayerBossBars.put(player.getUniqueId(), bossBar);
        if (oldBossBar != null) {
            player.hideBossBar(oldBossBar);
        }
        player.showBossBar(bossBar);
    }

    private void removeBossBar(Player player, String bossBarId) {
        Map<UUID, BossBar> perPlayerBossBars = activeBossBars.get(bossBarId);
        if (perPlayerBossBars == null) {
            return;
        }

        BossBar bossBar = perPlayerBossBars.remove(player.getUniqueId());
        if (bossBar != null) {
            player.hideBossBar(bossBar);
        }
        if (perPlayerBossBars.isEmpty()) {
            activeBossBars.remove(bossBarId, perPlayerBossBars);
        }
    }
}
