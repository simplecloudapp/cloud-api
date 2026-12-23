package app.simplecloud.api.internal.player;

import app.simplecloud.api.CloudApiException;
import app.simplecloud.api.internal.nats.NatsClient;
import app.simplecloud.api.player.CloudPlayer;
import app.simplecloud.api.player.ConnectOutcome;
import app.simplecloud.api.player.ConnectStatus;
import app.simplecloud.api.player.PlayerApi;
import app.simplecloud.api.player.PlayerClientSettings;
import app.simplecloud.api.player.PlayerProfile;
import app.simplecloud.api.player.PlayerSession;
import app.simplecloud.api.player.UpdateClientSettingsRequest;
import app.simplecloud.api.web.ApiException;
import app.simplecloud.api.web.models.ModelsConnectPlayerResponse;
import app.simplecloud.api.web.models.ModelsListPlayerProfilesResponse;
import app.simplecloud.api.web.models.ModelsListPlayerSessionsResponse;
import app.simplecloud.api.web.models.ModelsOnlinePlayerResponse;
import app.simplecloud.api.web.models.ModelsPlayerClientSettingsResponse;
import app.simplecloud.api.web.models.ModelsPlayerProfileResponse;
import app.simplecloud.api.web.models.ModelsPlayerResponse;
import app.simplecloud.api.web.models.ModelsPlayerSessionResponse;
import app.simplecloud.api.web.models.ModelsUpdateClientSettingsRequest;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Maps between the controller's REST models and the player API's types.
 */
final class PlayerHttpMapper {

    private PlayerHttpMapper() {
    }

    static CloudPlayer mapPlayer(PlayerApi playerApi, NatsClient natsClient, String networkId, ModelsPlayerResponse response) {
        return new CloudPlayerImpl(
                playerApi,
                natsClient,
                networkId,
                UUID.fromString(response.getId()),
                response.getName(),
                response.getDisplayName(),
                response.getConnectedProxyName(),
                response.getConnectedServerName(),
                Boolean.TRUE.equals(response.getOnline()),
                zeroIfNull(response.getOnlineTimeSeconds()),
                response.getSessionId(),
                response.getFirstSeen(),
                response.getLastSeen(),
                response.getProperties()
        );
    }

    static CloudPlayer mapPlayer(
            PlayerApi playerApi,
            NatsClient natsClient,
            String networkId,
            ModelsOnlinePlayerResponse response
    ) {
        assert response.getId() != null;
        return new CloudPlayerImpl(
                playerApi,
                natsClient,
                networkId,
                UUID.fromString(response.getId()),
                response.getName(),
                response.getDisplayName(),
                response.getConnectedProxyName(),
                response.getConnectedServerName(),
                Boolean.TRUE.equals(response.getOnline()),
                zeroIfNull(response.getOnlineTimeSeconds()),
                response.getSessionId(),
                response.getFirstSeen(),
                response.getLastSeen(),
                response.getProperties()
        );
    }

    static List<PlayerProfile> mapProfiles(ModelsListPlayerProfilesResponse response) {
        List<PlayerProfile> profiles = new ArrayList<>();
        if (response.getProfiles() == null) {
            return profiles;
        }
        for (ModelsPlayerProfileResponse profile : response.getProfiles()) {
            profiles.add(mapProfile(profile));
        }
        return profiles;
    }

    static PlayerProfile mapProfile(ModelsPlayerProfileResponse response) {
        PlayerProfile result = new PlayerProfile();
        result.setId(response.getId());
        result.setPlayerId(UUID.fromString(response.getPlayerId()));
        result.setName(response.getName());
        result.setTexture(emptyToNull(response.getTexture()));
        result.setCreatedAt(response.getCreatedAt());
        return result;
    }

    static List<PlayerSession> mapSessions(ModelsListPlayerSessionsResponse response) {
        List<PlayerSession> sessions = new ArrayList<>();
        if (response.getSessions() == null) {
            return sessions;
        }
        for (ModelsPlayerSessionResponse session : response.getSessions()) {
            sessions.add(mapSession(session, null));
        }
        return sessions;
    }

    static PlayerSession mapSession(
            ModelsPlayerSessionResponse response,
            @Nullable ModelsPlayerClientSettingsResponse settings
    ) {
        PlayerSession result = new PlayerSession();
        result.setId(response.getId());
        result.setNetworkId(response.getNetworkId());
        result.setPlayerId(UUID.fromString(response.getPlayerId()));
        result.setAddressHash(emptyToNull(response.getAddressHash()));
        result.setClientVersion(response.getClientVersion() != null ? response.getClientVersion() : 0);
        result.setOnlineMode(Boolean.TRUE.equals(response.getOnlineMode()));
        result.setLoginTime(response.getLoginTime());
        result.setLogoutTime(emptyToNull(response.getLogoutTime()));
        if (response.getDurationSeconds() != null) {
            result.setDurationSeconds(response.getDurationSeconds().longValue());
        }
        if (settings != null) {
            result.setClientSettings(mapClientSettings(settings));
        }
        return result;
    }

    static PlayerClientSettings mapClientSettings(ModelsPlayerClientSettingsResponse response) {
        PlayerClientSettings result = new PlayerClientSettings();
        result.setChatMode(PlayerClientSettings.ChatMode.parse(response.getChatMode()));
        result.setLocale(emptyToNull(response.getLocale()));
        result.setMainHand(PlayerClientSettings.MainHand.parse(response.getMainHand()));
        result.setViewDistance(response.getViewDistance() != null ? response.getViewDistance() : 0);
        result.setChatColors(Boolean.TRUE.equals(response.getChatColors()));
        result.setClientListingAllowed(Boolean.TRUE.equals(response.getClientListingAllowed()));
        result.setSkinParts(response.getSkinParts());
        return result;
    }

    static ModelsUpdateClientSettingsRequest mapClientSettingsUpdate(UpdateClientSettingsRequest update) {
        ModelsUpdateClientSettingsRequest result = new ModelsUpdateClientSettingsRequest();
        if (update.getChatMode() != null) {
            result.setChatMode(update.getChatMode().name());
        }
        result.setLocale(update.getLocale());
        if (update.getMainHand() != null) {
            result.setMainHand(update.getMainHand().name());
        }
        result.setViewDistance(update.getViewDistance());
        result.setChatColors(update.getChatColors());
        result.setClientListingAllowed(update.getClientListingAllowed());
        result.setSkinParts(update.getSkinParts());
        return result;
    }

    static ConnectOutcome mapConnectOutcome(@Nullable ModelsConnectPlayerResponse response) {
        if (response == null || response.getResult() == null) {
            throw new CloudApiException(
                    CloudApiException.Reason.UNKNOWN,
                    "The controller's connect answer has no result"
            );
        }
        ConnectStatus status = switch (response.getResult()) {
            case ConnectResultSuccess -> ConnectStatus.SUCCESS;
            case ConnectResultAlreadyConnected -> ConnectStatus.ALREADY_CONNECTED;
            case ConnectResultNoServerAvailable -> ConnectStatus.NO_SERVER_AVAILABLE;
            case ConnectResultServerNotFound -> ConnectStatus.SERVER_NOT_REGISTERED;
            case ConnectResultFailed -> ConnectStatus.FAILED;
        };
        return ConnectOutcome.of(status, response.getServerName());
    }

    /**
     * Tells an offline player apart from an unknown target. The controller answers both with 404, and only
     * the text differs. Plugins built with version 0.1.0-platform.61 of this library match the same text, so
     * the controller can't change it.
     */
    static ConnectOutcome mapConnectNotFound(ApiException notFound) {
        String body = notFound.getResponseBody();
        boolean playerNotOnline = body != null && body.contains("Player is not online");
        ConnectStatus status = playerNotOnline ? ConnectStatus.PLAYER_NOT_ONLINE : ConnectStatus.TARGET_NOT_FOUND;
        return ConnectOutcome.of(status, null);
    }

    private static long zeroIfNull(@Nullable Integer value) {
        return value != null ? value.longValue() : 0L;
    }

    private static @Nullable String emptyToNull(@Nullable String value) {
        return value == null || value.isEmpty() ? null : value;
    }
}
