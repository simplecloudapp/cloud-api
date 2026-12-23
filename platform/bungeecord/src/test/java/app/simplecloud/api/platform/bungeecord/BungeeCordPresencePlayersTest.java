package app.simplecloud.api.platform.bungeecord;

import app.simplecloud.api.internal.integration.player.PlayerSessions;
import build.buf.gen.simplecloud.controller.v2.ProxyPresencePlayerSnapshot;
import net.md_5.bungee.api.ProxyServer;
import net.md_5.bungee.api.connection.ProxiedPlayer;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.*;

class BungeeCordPresencePlayersTest {

    @Test
    void snapshotCarriesTheLoginTimeAndSessionId() {
        UUID playerId = UUID.randomUUID();
        ProxiedPlayer player = mock(ProxiedPlayer.class);
        when(player.getUniqueId()).thenReturn(playerId);
        ProxyServer proxy = mock(ProxyServer.class);
        when(proxy.getPlayers()).thenReturn(List.of(player));
        PlayerSessions playerSessions = new PlayerSessions();
        playerSessions.start(playerId);
        playerSessions.setSessionId(playerId, "session-1");
        BungeeCordPresencePlayers presencePlayers = new BungeeCordPresencePlayers(proxy, "proxy-1", playerSessions);

        ProxyPresencePlayerSnapshot snapshot = presencePlayers.getProxyPresencePlayers().get(0).toProto();

        assertEquals(playerId.toString(), snapshot.getPlayerId());
        assertEquals("proxy-1", snapshot.getConnectedProxyName());
        assertEquals(playerSessions.getLoginTimeMillis(playerId), snapshot.getLoginTimestampUnixMillis());
        assertEquals("session-1", snapshot.getSessionId());
    }
}
