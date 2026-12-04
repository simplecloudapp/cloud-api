package app.simplecloud.api.presence;

import build.buf.gen.simplecloud.controller.v2.ProxyPresencePlayerSnapshot;
import org.jetbrains.annotations.ApiStatus;

/**
 * A player on a proxy, as the proxy reports it to the controller. The controller compares these reports
 * with its own player list to find players that it thinks are online but are not.
 *
 * @param playerId                 the player's UUID as a string
 * @param name                     the player's name
 * @param displayName              the display name, or the name if empty
 * @param connectedServerName      the cloud name of the server the player is on, or empty if none
 * @param connectedProxyName       the cloud name of the proxy
 * @param loginTimestampUnixMillis when the player logged in, in Unix milliseconds
 * @param clientLanguage           the client language, such as {@code en_us}, or empty if unknown
 * @param clientVersion            the protocol version of the client
 * @param onlineMode               whether the proxy runs in online mode
 * @param sessionId                the session ID, or empty if unknown
 */
public record ProxyPresencePlayer(
        String playerId,
        String name,
        String displayName,
        String connectedServerName,
        String connectedProxyName,
        long loginTimestampUnixMillis,
        String clientLanguage,
        int clientVersion,
        boolean onlineMode,
        String sessionId) {

    public ProxyPresencePlayer {
        playerId = normalize(playerId);
        name = normalize(name);
        displayName = normalize(displayName);
        if (displayName.isEmpty()) {
            displayName = name;
        }
        connectedServerName = normalize(connectedServerName);
        connectedProxyName = normalize(connectedProxyName);
        loginTimestampUnixMillis = Math.max(0L, loginTimestampUnixMillis);
        clientLanguage = normalize(clientLanguage);
        sessionId = normalize(sessionId);
    }

    /**
     * @deprecated use {@link #playerId()}; will be removed in 1.0.0
     */
    @Deprecated(forRemoval = true)
    @ApiStatus.ScheduledForRemoval(inVersion = "1.0.0")
    public String getPlayerId() {
        return playerId;
    }

    /**
     * @deprecated use {@link #name()}; will be removed in 1.0.0
     */
    @Deprecated(forRemoval = true)
    @ApiStatus.ScheduledForRemoval(inVersion = "1.0.0")
    public String getName() {
        return name;
    }

    /**
     * @deprecated use {@link #connectedServerName()}; will be removed in 1.0.0
     */
    @Deprecated(forRemoval = true)
    @ApiStatus.ScheduledForRemoval(inVersion = "1.0.0")
    public String getConnectedServerName() {
        return connectedServerName;
    }

    /**
     * Returns the fields that make the proxy send a new report when they change.
     *
     * @return the player ID and the server name, separated by a unit separator
     */
    public String hashRecord() {
        return playerId + '\u001f' + connectedServerName;
    }

    /**
     * Converts this player to the protobuf message sent to the controller.
     *
     * @return the protobuf message
     */
    public ProxyPresencePlayerSnapshot toProto() {
        return ProxyPresencePlayerSnapshot.newBuilder()
                .setPlayerId(playerId)
                .setName(name)
                .setDisplayName(displayName)
                .setConnectedServerName(connectedServerName)
                .setConnectedProxyName(connectedProxyName)
                .setLoginTimestampUnixMillis(loginTimestampUnixMillis)
                .setClientLanguage(clientLanguage)
                .setClientVersion(clientVersion)
                .setOnlineMode(onlineMode)
                .setSessionId(sessionId)
                .build();
    }

    private static String normalize(String value) {
        return value == null ? "" : value;
    }
}
