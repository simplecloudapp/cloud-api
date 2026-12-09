package app.simplecloud.api.platform.shared.player;

import org.jetbrains.annotations.Nullable;

import java.net.SocketAddress;
import java.util.Locale;
import java.util.UUID;

public record ConnectingPlayer(
        UUID id,
        String name,
        String displayName,
        SocketAddress address,
        @Nullable Locale locale,
        int protocolVersion,
        boolean onlineMode,
        @Nullable String texture) {}
