package app.simplecloud.api.internal.integration.player;

import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** The sessions of the players on this proxy. The ID of a session is empty until the controller accepts the login. */
public class PlayerSessions {

    private final Map<UUID, Session> sessions = new ConcurrentHashMap<>();

    public void start(UUID playerId) {
        sessions.put(playerId, new Session(System.currentTimeMillis(), ""));
    }

    /** Does nothing if the player already left. */
    public void setSessionId(UUID playerId, String sessionId) {
        sessions.computeIfPresent(playerId, (ignored, session) -> new Session(session.loginTimeMillis(), sessionId));
    }

    public void end(UUID playerId) {
        sessions.remove(playerId);
    }

    public @Nullable String findSessionId(UUID playerId) {
        Session session = sessions.get(playerId);
        if (session == null || session.id().isEmpty()) {
            return null;
        }
        return session.id();
    }

    /** Returns 0 for a player without a session. */
    public long getLoginTimeMillis(UUID playerId) {
        Session session = sessions.get(playerId);
        return session != null ? session.loginTimeMillis() : 0;
    }

    private record Session(long loginTimeMillis, String id) {
    }
}
