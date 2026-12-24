package app.simplecloud.api.internal.integration.player;

import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PlayerSessionsTest {

    private final UUID playerId = UUID.randomUUID();
    private final PlayerSessions sessions = new PlayerSessions();

    @Test
    void sessionHasNoIdUntilTheControllerAcceptsTheLogin() {
        sessions.start(playerId);
        assertNull(sessions.findSessionId(playerId));

        sessions.setSessionId(playerId, "session-1");
        assertEquals("session-1", sessions.findSessionId(playerId));
    }

    @Test
    void emptySessionIdCountsAsMissing() {
        sessions.start(playerId);
        sessions.setSessionId(playerId, "");

        assertNull(sessions.findSessionId(playerId));
    }

    @Test
    void sessionIdDoesNotChangeTheLoginTime() {
        long beforeLogin = System.currentTimeMillis();
        sessions.start(playerId);
        long loginTimeMillis = sessions.getLoginTimeMillis(playerId);

        sessions.setSessionId(playerId, "session-1");

        assertTrue(loginTimeMillis >= beforeLogin);
        assertEquals(loginTimeMillis, sessions.getLoginTimeMillis(playerId));
    }

    @Test
    void endedSessionIsNotStartedAgainByALateSessionId() {
        sessions.start(playerId);
        sessions.end(playerId);

        sessions.setSessionId(playerId, "session-1");

        assertNull(sessions.findSessionId(playerId));
        assertEquals(0, sessions.getLoginTimeMillis(playerId));
    }
}
