package app.simplecloud.api.platform.bungeecord;

import app.simplecloud.api.internal.integration.player.LoginResult;
import app.simplecloud.api.internal.integration.player.PlayerLogin;
import app.simplecloud.api.internal.integration.player.PlayerSessionReporter;
import app.simplecloud.api.internal.integration.presence.ProxyPresenceTracker;
import app.simplecloud.api.platform.shared.LuckPermsSynchronizer;
import app.simplecloud.api.player.PlayerClientSettings;
import net.md_5.bungee.api.SkinConfiguration;
import net.md_5.bungee.api.connection.PendingConnection;
import net.md_5.bungee.api.connection.ProxiedPlayer;
import net.md_5.bungee.api.event.PlayerDisconnectEvent;
import net.md_5.bungee.api.event.PostLoginEvent;
import net.md_5.bungee.api.event.ServerSwitchEvent;
import net.md_5.bungee.api.event.SettingsChangedEvent;
import net.md_5.bungee.api.plugin.Listener;
import net.md_5.bungee.api.plugin.Plugin;
import net.md_5.bungee.event.EventHandler;
import net.md_5.bungee.event.EventPriority;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.logging.Level;
import java.util.logging.Logger;

public class PlayerConnectionListener implements Listener {

    private static final Logger logger = Logger.getLogger(PlayerConnectionListener.class.getName());
    private static final long LOGIN_WAIT_SECONDS = 5;

    private final Plugin plugin;
    private final PlayerSessionReporter playerSessionReporter;
    private final ProxyPresenceTracker proxyPresenceTracker;
    private final String proxyName;
    private final LuckPermsSynchronizer luckPermsSynchronizer;

    public PlayerConnectionListener(
            Plugin plugin,
            PlayerSessionReporter playerSessionReporter,
            ProxyPresenceTracker proxyPresenceTracker,
            String proxyName,
            LuckPermsSynchronizer luckPermsSynchronizer
    ) {
        this.plugin = plugin;
        this.playerSessionReporter = playerSessionReporter;
        this.proxyPresenceTracker = proxyPresenceTracker;
        this.proxyName = proxyName;
        this.luckPermsSynchronizer = luckPermsSynchronizer;
    }

    @EventHandler(priority = EventPriority.LOW)
    public void onPlayerJoin(PostLoginEvent event) {
        ProxiedPlayer player = event.getPlayer();
        proxyPresenceTracker.trackLogin(player.getUniqueId().toString());

        CompletableFuture<Void> registration = registerLogin(player);
        // Keep the initial backend connection behind controller registration.
        event.registerIntent(plugin);
        // The wait ends on a copy, so a login failure after it is still logged.
        CompletableFuture<Void> registrationOrTimeout =
                registration.copy().completeOnTimeout(null, LOGIN_WAIT_SECONDS, TimeUnit.SECONDS);
        registrationOrTimeout.whenComplete((ignored, failure) -> event.completeIntent(plugin));
    }

    private CompletableFuture<Void> registerLogin(ProxiedPlayer player) {
        PlayerLogin login = toPlayerLogin(player);
        CompletableFuture<LoginResult> loginReport = playerSessionReporter.reportLogin(login);
        CompletableFuture<Void> loginApplied = loginReport.thenAccept(result -> applyLoginResult(player, result));
        return loginApplied.exceptionally(failure -> {
            logger.log(Level.SEVERE, "Failed to send login event for " + player.getName(), failure);
            return null;
        });
    }

    private PlayerLogin toPlayerLogin(ProxiedPlayer player) {
        PendingConnection connection = player.getPendingConnection();
        String connectedProxyName = proxyName != null && !proxyName.isBlank() ? proxyName : "unknown";
        String addressHash = String.valueOf(connection.getSocketAddress().hashCode());
        String clientLanguage = player.getLocale() != null ? player.getLocale().toString() : "en_US";
        return new PlayerLogin(
                player.getUniqueId(),
                player.getName(),
                player.getDisplayName(),
                connectedProxyName,
                addressHash,
                clientLanguage,
                connection.getVersion(),
                connection.isOnlineMode(),
                null
        );
    }

    private void applyLoginResult(ProxiedPlayer player, LoginResult result) {
        if (!result.isSuccess()) {
            logger.warning("Login failed for " + player.getName() + ": " + result.getErrorMessage());
            return;
        }
        UUID playerId = player.getUniqueId();
        String sessionId = result.getSessionId();
        proxyPresenceTracker.updateSessionId(playerId.toString(), sessionId);
        luckPermsSynchronizer.synchronize(playerId);
        if (player.getLocale() != null) {
            sendClientSettings(player, sessionId);
        }
    }

    @EventHandler
    public void onPlayerQuit(PlayerDisconnectEvent event) {
        ProxiedPlayer player = event.getPlayer();
        UUID playerId = player.getUniqueId();

        playerSessionReporter.reportDisconnect(playerId)
                .exceptionally(e -> {
                    logger.log(Level.SEVERE, "Failed to send disconnect event for " + player.getName(), e);
                    return null;
                });
        proxyPresenceTracker.remove(playerId.toString());
        luckPermsSynchronizer.forget(playerId);
    }

    @EventHandler
    public void onSettingsChanged(SettingsChangedEvent event) {
        ProxiedPlayer player = event.getPlayer();
        String sessionId = proxyPresenceTracker.getSessionId(player.getUniqueId().toString());
        // Settings sent before the login completed are picked up once the session exists.
        if (sessionId == null) {
            return;
        }

        sendClientSettings(player, sessionId);
    }

    @EventHandler
    public void onServerSwitch(ServerSwitchEvent event) {
        ProxiedPlayer player = event.getPlayer();
        if (player.getServer() == null) {
            return;
        }

        String newServerName = player.getServer().getInfo().getName();
        playerSessionReporter.reportServerSwitch(player.getUniqueId(), newServerName)
                .exceptionally(e -> {
                    logger.log(Level.SEVERE, "Failed to send server switch event for " + player.getName(), e);
                    return null;
                });
    }

    private void sendClientSettings(ProxiedPlayer player, String sessionId) {
        playerSessionReporter.reportClientSettings(sessionId, toClientSettings(player))
                .exceptionally(e -> {
                    logger.log(Level.SEVERE, "Failed to send client settings for " + player.getName(), e);
                    return null;
                });
    }

    static PlayerClientSettings toClientSettings(ProxiedPlayer player) {
        PlayerClientSettings result = new PlayerClientSettings();
        if (player.getChatMode() != null) {
            result.setChatMode(switch (player.getChatMode()) {
                case SHOWN -> PlayerClientSettings.ChatMode.ENABLED;
                case COMMANDS_ONLY -> PlayerClientSettings.ChatMode.COMMANDS_ONLY;
                case HIDDEN -> PlayerClientSettings.ChatMode.HIDDEN;
            });
        }
        result.setLocale(player.getLocale() != null ? player.getLocale().toString() : null);
        if (player.getMainHand() != null) {
            result.setMainHand(player.getMainHand() == ProxiedPlayer.MainHand.LEFT
                    ? PlayerClientSettings.MainHand.LEFT
                    : PlayerClientSettings.MainHand.RIGHT);
        }
        result.setViewDistance(player.getViewDistance());
        result.setChatColors(player.hasChatColors());
        // Bungee does not expose the client listing flag.
        result.setClientListingAllowed(true);
        result.setSkinParts(toSkinParts(player.getSkinParts()));
        return result;
    }

    private static List<String> toSkinParts(SkinConfiguration skinParts) {
        List<String> result = new ArrayList<>();
        if (skinParts == null) {
            return result;
        }
        if (skinParts.hasCape()) result.add("CAPE");
        if (skinParts.hasJacket()) result.add("JACKET");
        if (skinParts.hasLeftSleeve()) result.add("LEFT_SLEEVE");
        if (skinParts.hasRightSleeve()) result.add("RIGHT_SLEEVE");
        if (skinParts.hasLeftPants()) result.add("LEFT_PANTS");
        if (skinParts.hasRightPants()) result.add("RIGHT_PANTS");
        if (skinParts.hasHat()) result.add("HAT");
        return result;
    }
}
