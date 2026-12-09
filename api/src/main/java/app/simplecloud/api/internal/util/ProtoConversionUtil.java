package app.simplecloud.api.internal.util;

import app.simplecloud.api.presence.ProxyPresencePlayer;
import app.simplecloud.api.server.ServerState;
import app.simplecloud.api.web.models.ModelsServerSummary;
import build.buf.gen.simplecloud.controller.v2.ProxyPresencePlayerSnapshot;
import org.jetbrains.annotations.Nullable;

/**
 * Utility class for converting protobuf enums to API models.
 */
public final class ProtoConversionUtil {

    private ProtoConversionUtil() {}

    public static @Nullable String convertServerStateToString(
            build.buf.gen.simplecloud.controller.v2.ServerState protoState) {
        if (protoState == null) {
            return null;
        }

        String name = protoState.name();
        if (name == null || name.isEmpty() || name.equals("UNRECOGNIZED") || name.endsWith("_UNSPECIFIED")) {
            return null;
        }

        if (name.startsWith("SERVER_STATE_")) {
            return name.substring("SERVER_STATE_".length());
        }

        return name;
    }

    public static ServerState convertServerState(build.buf.gen.simplecloud.controller.v2.ServerState protoState) {
        if (protoState == null) {
            return ServerState.UNKNOWN_STATE;
        }

        String name = protoState.name();
        if (name.startsWith("SERVER_STATE_")) {
            name = name.substring("SERVER_STATE_".length());
        }

        try {
            return ServerState.valueOf(name);
        } catch (IllegalArgumentException e) {
            return ServerState.UNKNOWN_STATE;
        }
    }

    public static ServerState convertServerState(@Nullable ModelsServerSummary.StateEnum state) {
        if (state == null) {
            return ServerState.UNKNOWN_STATE;
        }
        try {
            return ServerState.parse(state.getValue());
        } catch (IllegalArgumentException ignored) {
            return ServerState.UNKNOWN_STATE;
        }
    }

    public static @Nullable String convertServerTypeToString(
            build.buf.gen.simplecloud.controller.v2.ServerType protoType) {
        if (protoType == null) {
            return null;
        }

        String name = protoType.name();
        if (name == null || name.isEmpty() || name.equals("UNRECOGNIZED")) {
            return null;
        }

        if (name.startsWith("SERVER_TYPE_")) {
            return name.substring("SERVER_TYPE_".length());
        }

        return name;
    }

    public static ProxyPresencePlayerSnapshot toProto(ProxyPresencePlayer player) {
        return ProxyPresencePlayerSnapshot.newBuilder()
                .setPlayerId(player.playerId())
                .setName(player.name())
                .setDisplayName(player.displayName())
                .setConnectedServerName(player.connectedServerName())
                .setConnectedProxyName(player.connectedProxyName())
                .setLoginTimestampUnixMillis(player.loginTimestampUnixMillis())
                .setClientLanguage(player.clientLanguage())
                .setClientVersion(player.clientVersion())
                .setOnlineMode(player.onlineMode())
                .setSessionId(player.sessionId())
                .build();
    }

    public static @Nullable String convertChatModeToString(build.buf.gen.simplecloud.player.v2.ChatMode protoChatMode) {
        return convertPlayerEnumToString(protoChatMode, "CHAT_MODE_");
    }

    public static @Nullable String convertMainHandToString(build.buf.gen.simplecloud.player.v2.MainHand protoMainHand) {
        return convertPlayerEnumToString(protoMainHand, "MAIN_HAND_");
    }

    private static @Nullable String convertPlayerEnumToString(Enum<?> protoEnum, String prefix) {
        if (protoEnum == null) {
            return null;
        }

        String name = protoEnum.name();
        if (name.isEmpty() || name.equals("UNRECOGNIZED") || name.endsWith("_UNSPECIFIED")) {
            return null;
        }

        if (name.startsWith(prefix)) {
            return name.substring(prefix.length());
        }

        return name;
    }
}
