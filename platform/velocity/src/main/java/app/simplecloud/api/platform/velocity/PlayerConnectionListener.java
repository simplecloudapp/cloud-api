package app.simplecloud.api.platform.velocity;

import app.simplecloud.api.internal.integration.player.PlayerLogin;
import app.simplecloud.api.internal.integration.player.PlayerSessionReporter;
import app.simplecloud.api.internal.integration.player.PlayerSessions;
import app.simplecloud.api.platform.shared.LuckPermsSynchronizer;
import app.simplecloud.api.player.PlayerClientSettings;
import com.velocitypowered.api.event.EventTask;
import com.velocitypowered.api.event.Subscribe;
import com.velocitypowered.api.event.connection.DisconnectEvent;
import com.velocitypowered.api.event.connection.PostLoginEvent;
import com.velocitypowered.api.event.player.PlayerSettingsChangedEvent;
import com.velocitypowered.api.event.player.ServerConnectedEvent;
import com.velocitypowered.api.proxy.Player;
import com.velocitypowered.api.proxy.player.PlayerSettings;
import com.velocitypowered.api.proxy.player.SkinParts;
import com.velocitypowered.api.util.GameProfile;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

public class PlayerConnectionListener {

    private static final Logger logger = LoggerFactory.getLogger(PlayerConnectionListener.class);
    private static final long LOGIN_WAIT_SECONDS = 5;

    private final PlayerSessionReporter playerSessionReporter;
    private final PlayerSessions playerSessions;
    private final String proxyName;
    private final LuckPermsSynchronizer luckPermsSynchronizer;

    public PlayerConnectionListener(
            PlayerSessionReporter playerSessionReporter,
            PlayerSessions playerSessions,
            String proxyName,
            LuckPermsSynchronizer luckPermsSynchronizer
    ) {
        this.playerSessionReporter = playerSessionReporter;
        this.playerSessions = playerSessions;
        this.proxyName = proxyName;
        this.luckPermsSynchronizer = luckPermsSynchronizer;
    }

    @Subscribe(priority = 100)
    public EventTask onPlayerJoin(PostLoginEvent event) {
        Player player = event.getPlayer();
        playerSessions.start(player.getUniqueId());

        CompletableFuture<Void> registration = registerLogin(player);
        // The wait ends on a copy, so a login failure after it is still logged.
        CompletableFuture<Void> registrationOrTimeout =
                registration.copy().completeOnTimeout(null, LOGIN_WAIT_SECONDS, TimeUnit.SECONDS);
        // Keep later login listeners and the initial backend connection behind registration.
        return EventTask.resumeWhenComplete(registrationOrTimeout);
    }

    private CompletableFuture<Void> registerLogin(Player player) {
        PlayerLogin login = toPlayerLogin(player);
        CompletableFuture<String> newSessionId = playerSessionReporter.reportLogin(login);
        CompletableFuture<Void> loginCompleted = newSessionId.thenAccept(sessionId -> completeLogin(player, sessionId));
        return loginCompleted.exceptionally(failure -> {
            logger.warn("Login failed for {}: {}", player.getUsername(), failure.getMessage());
            return null;
        });
    }

    private PlayerLogin toPlayerLogin(Player player) {
        String connectedProxyName = proxyName != null && !proxyName.isBlank() ? proxyName : "unknown";
        String addressHash = String.valueOf(player.getRemoteAddress().hashCode());
        String clientLanguage = player.getEffectiveLocale() != null ? player.getEffectiveLocale().toString() : "en_US";
        return new PlayerLogin(
                player.getUniqueId(),
                player.getUsername(),
                player.getUsername(),
                connectedProxyName,
                addressHash,
                clientLanguage,
                player.getProtocolVersion().getProtocol(),
                player.isOnlineMode(),
                findTexture(player)
        );
    }

    private static @Nullable String findTexture(Player player) {
        for (GameProfile.Property property : player.getGameProfile().getProperties()) {
            if (property.getName().equals("textures")) {
                return property.getValue();
            }
        }
        return null;
    }

    private void completeLogin(Player player, String sessionId) {
        UUID playerId = player.getUniqueId();
        playerSessions.setSessionId(playerId, sessionId);
        luckPermsSynchronizer.startSynchronizing(playerId);
        if (player.hasSentPlayerSettings()) {
            sendClientSettings(player, sessionId, player.getPlayerSettings());
        }
    }

    @Subscribe
    public void onPlayerQuit(DisconnectEvent event) {
        Player player = event.getPlayer();
        UUID playerId = player.getUniqueId();

        playerSessionReporter.reportDisconnect(playerId)
                .exceptionally(e -> {
                    logger.error("Failed to send disconnect event for {}: {}", player.getUsername(), e.getMessage());
                    return null;
                });
        playerSessions.end(playerId);
        luckPermsSynchronizer.stopSynchronizing(playerId);
    }

    @Subscribe
    public void onPlayerSettingsChanged(PlayerSettingsChangedEvent event) {
        Player player = event.getPlayer();
        String sessionId = playerSessions.findSessionId(player.getUniqueId());
        // Settings sent before the login completed are picked up once the session exists.
        if (sessionId == null) {
            return;
        }

        sendClientSettings(player, sessionId, event.getPlayerSettings());
    }

    @Subscribe
    public void onServerConnected(ServerConnectedEvent event) {
        Player player = event.getPlayer();
        String newServerName = event.getServer().getServerInfo().getName();

        playerSessionReporter.reportServerSwitch(player.getUniqueId(), newServerName)
                .exceptionally(e -> {
                    logger.error("Failed to send server switch event for {}: {}", player.getUsername(), e.getMessage());
                    return null;
                });
    }

    private void sendClientSettings(Player player, String sessionId, PlayerSettings settings) {
        playerSessionReporter.reportClientSettings(sessionId, toClientSettings(settings))
                .exceptionally(e -> {
                    logger.error("Failed to send client settings for {}: {}", player.getUsername(), e.getMessage());
                    return null;
                });
    }

    static PlayerClientSettings toClientSettings(PlayerSettings settings) {
        PlayerClientSettings result = new PlayerClientSettings();
        result.setChatMode(switch (settings.getChatMode()) {
            case SHOWN -> PlayerClientSettings.ChatMode.ENABLED;
            case COMMANDS_ONLY -> PlayerClientSettings.ChatMode.COMMANDS_ONLY;
            case HIDDEN -> PlayerClientSettings.ChatMode.HIDDEN;
        });
        result.setLocale(settings.getLocale() != null ? settings.getLocale().toString() : null);
        result.setMainHand(settings.getMainHand() == PlayerSettings.MainHand.LEFT
                ? PlayerClientSettings.MainHand.LEFT
                : PlayerClientSettings.MainHand.RIGHT);
        result.setViewDistance(settings.getViewDistance());
        result.setChatColors(settings.hasChatColors());
        result.setClientListingAllowed(settings.isClientListingAllowed());
        result.setSkinParts(toSkinParts(settings.getSkinParts()));
        return result;
    }

    private static List<String> toSkinParts(SkinParts skinParts) {
        List<String> result = new ArrayList<>();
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
