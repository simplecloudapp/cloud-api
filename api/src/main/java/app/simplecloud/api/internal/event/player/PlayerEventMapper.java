package app.simplecloud.api.internal.event.player;

import app.simplecloud.api.internal.ProtoEnumMapper;
import app.simplecloud.api.player.PlayerClientSettings;
import app.simplecloud.api.player.PlayerProfile;

import java.time.Instant;
import java.util.UUID;

final class PlayerEventMapper {

    private PlayerEventMapper() {
    }

    static PlayerProfile mapProfile(build.buf.gen.simplecloud.player.v2.PlayerProfile proto) {
        PlayerProfile profile = new PlayerProfile();
        profile.setId(proto.getId());
        profile.setPlayerId(UUID.fromString(proto.getPlayerId()));
        profile.setName(proto.getName());
        profile.setTexture(emptyToNull(proto.getTexture()));
        profile.setCreatedAt(toIsoTimestamp(proto.getCreatedAt()));
        return profile;
    }

    static PlayerClientSettings mapClientSettings(build.buf.gen.simplecloud.player.v2.PlayerClientSettings proto) {
        PlayerClientSettings settings = new PlayerClientSettings();
        settings.setChatMode(PlayerClientSettings.ChatMode.parse(ProtoEnumMapper.mapChatModeName(proto.getChatMode())));
        settings.setLocale(emptyToNull(proto.getLocale()));
        settings.setMainHand(PlayerClientSettings.MainHand.parse(ProtoEnumMapper.mapMainHandName(proto.getMainHand())));
        settings.setViewDistance(proto.getViewDistance());
        settings.setChatColors(proto.getChatColors());
        settings.setClientListingAllowed(proto.getClientListingAllowed());
        settings.setSkinParts(proto.getSkinPartsList());
        return settings;
    }

    static String toIsoTimestamp(long epochMillis) {
        return epochMillis > 0 ? Instant.ofEpochMilli(epochMillis).toString() : null;
    }

    static String emptyToNull(String value) {
        return value == null || value.isEmpty() ? null : value;
    }
}
