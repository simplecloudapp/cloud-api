package app.simplecloud.api.platform.velocity;

import app.simplecloud.api.internal.integration.player.PlayerSessions;
import build.buf.gen.simplecloud.controller.v2.ProxyPresencePlayerSnapshot;
import com.velocitypowered.api.network.ProtocolVersion;
import com.velocitypowered.api.proxy.Player;
import com.velocitypowered.api.proxy.ProxyServer;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.*;

class VelocityPresencePlayersTest {

    @Test
    void snapshotCarriesTheLoginTimeAndSessionId() {
        UUID playerId = UUID.randomUUID();
        Player player = mock(Player.class);
        when(player.getUniqueId()).thenReturn(playerId);
        when(player.getProtocolVersion()).thenReturn(ProtocolVersion.MINECRAFT_1_21);
        ProxyServer proxyServer = mock(ProxyServer.class);
        when(proxyServer.getAllPlayers()).thenReturn(List.of(player));
        PlayerSessions playerSessions = new PlayerSessions();
        playerSessions.start(playerId);
        playerSessions.setSessionId(playerId, "session-1");
        VelocityPresencePlayers presencePlayers = new VelocityPresencePlayers(proxyServer, "proxy-1", playerSessions);

        ProxyPresencePlayerSnapshot snapshot = presencePlayers.getProxyPresencePlayers().get(0).toProto();

        assertEquals(playerId.toString(), snapshot.getPlayerId());
        assertEquals("proxy-1", snapshot.getConnectedProxyName());
        assertEquals(playerSessions.getLoginTimeMillis(playerId), snapshot.getLoginTimestampUnixMillis());
        assertEquals("session-1", snapshot.getSessionId());
    }
}
