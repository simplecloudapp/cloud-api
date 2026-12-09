package app.simplecloud.api.internal.event.player;

import app.simplecloud.api.internal.player.CloudPlayerImpl;
import app.simplecloud.api.internal.util.ProtoConversionUtil;
import app.simplecloud.api.player.CloudPlayer;
import app.simplecloud.api.player.PlayerApi;
import app.simplecloud.api.player.PlayerClientSettings;
import app.simplecloud.api.player.PlayerProfile;
import build.buf.gen.simplecloud.player.v2.PlayerConfig;
import io.nats.client.Connection;
import org.jetbrains.annotations.Nullable;

import java.time.Instant;
import java.util.UUID;

final class PlayerEventModelMapper {

    private PlayerEventModelMapper() {}

    static CloudPlayer mapPlayer(
            PlayerApi playerApi, Connection nats, String networkId, PlayerConfig config, boolean online) {
        return new CloudPlayerImpl(
                playerApi,
                nats,
                networkId,
                UUID.fromString(config.getUniqueId()),
                config.getName(),
                emptyToNull(config.getDisplayName()),
                emptyToNull(config.getConnectedProxyName()),
                emptyToNull(config.getConnectedServerName()),
                config.hasConnection() ? config.getConnection().getOnline() : online,
                config.getOnlineTimeSeconds(),
                emptyToNull(config.getSessionId()),
                toIsoTimestamp(config.getFirstSeen()),
                toIsoTimestamp(config.getLastSeen()),
                config.getPropertiesMap());
    }

    static PlayerProfile mapProfile(build.buf.gen.simplecloud.player.v2.PlayerProfile proto) {
        return new PlayerProfile(
                proto.getId(),
                UUID.fromString(proto.getPlayerId()),
                proto.getName(),
                emptyToNull(proto.getTexture()),
                proto.getCreatedAt() > 0 ? Instant.ofEpochMilli(proto.getCreatedAt()) : null);
    }

    static PlayerClientSettings mapClientSettings(build.buf.gen.simplecloud.player.v2.PlayerClientSettings proto) {
        return new PlayerClientSettings(
                PlayerClientSettings.ChatMode.parse(ProtoConversionUtil.convertChatModeToString(proto.getChatMode())),
                emptyToNull(proto.getLocale()),
                PlayerClientSettings.MainHand.parse(ProtoConversionUtil.convertMainHandToString(proto.getMainHand())),
                proto.getViewDistance(),
                proto.getChatColors(),
                proto.getClientListingAllowed(),
                proto.getSkinPartsList());
    }

    static @Nullable String toIsoTimestamp(long epochMillis) {
        return epochMillis > 0 ? Instant.ofEpochMilli(epochMillis).toString() : null;
    }

    static @Nullable String emptyToNull(String value) {
        return value == null || value.isEmpty() ? null : value;
    }
}
