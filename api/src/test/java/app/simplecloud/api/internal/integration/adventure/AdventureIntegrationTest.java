package app.simplecloud.api.internal.integration.adventure;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import app.simplecloud.api.audience.AudienceApi;
import app.simplecloud.api.internal.audience.AudienceApiImpl;
import app.simplecloud.api.support.Await;
import app.simplecloud.api.support.NatsTest;
import app.simplecloud.api.support.TestNats;
import io.nats.client.Connection;
import net.kyori.adventure.audience.Audience;
import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.text.Component;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.UUID;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;

@NatsTest
class AdventureIntegrationTest {

    private static final UUID ONLINE_PLAYER = UUID.fromString("11111111-1111-1111-1111-111111111111");

    private final String networkId = TestNats.randomNetworkId();
    private final BlockingQueue<Component> messages = new LinkedBlockingQueue<>();
    private final BlockingQueue<BossBar> shownBossBars = new LinkedBlockingQueue<>();
    private Connection serverConnection;
    private Connection senderConnection;
    private AdventureIntegration integration;

    @BeforeEach
    void startServer() throws Exception {
        serverConnection = TestNats.connect();
        senderConnection = TestNats.connect();
        Audience player = new Audience() {
            @Override
            public void sendMessage(Component message) {
                messages.add(message);
            }

            @Override
            public void showBossBar(BossBar bar) {
                shownBossBars.add(bar);
            }
        };
        PlayerAudiences players = new PlayerAudiences() {
            @Override
            public void runForPlayer(UUID playerId, PlayerAction action) {
                if (ONLINE_PLAYER.equals(playerId)) {
                    action.run(playerId, player);
                }
            }

            @Override
            public void runForAllPlayers(PlayerAction action) {
                action.run(ONLINE_PLAYER, player);
            }
        };
        integration = new AdventureIntegration(serverConnection, networkId, players, "server-1", "lobby");
        integration.start();
        integration.trackPlayer(ONLINE_PLAYER);
        serverConnection.flush(TestNats.TIMEOUT);
    }

    @AfterEach
    void stopServer() throws InterruptedException {
        integration.stop();
        serverConnection.close();
        senderConnection.close();
    }

    @Test
    void messageToAPlayerReachesThatPlayer() throws InterruptedException {
        audiences().forPlayer(ONLINE_PLAYER).sendMessage(Component.text("hello"));

        assertEquals(Component.text("hello"), TestNats.next(messages));
    }

    @Test
    void forgottenPlayerNoLongerReceivesMessages() throws Exception {
        integration.forgetPlayer(ONLINE_PLAYER);
        serverConnection.flush(TestNats.TIMEOUT);

        audiences().forPlayer(ONLINE_PLAYER).sendMessage(Component.text("gone"));
        audiences().forServer("server-1").sendMessage(Component.text("still here"));

        assertEquals(Component.text("still here"), TestNats.next(messages));
        assertTrue(messages.isEmpty());
    }

    @Test
    void groupBroadcastReachesPlayersOfThatGroupOnly() throws InterruptedException {
        audiences().forGroup("game").sendMessage(Component.text("other group"));
        audiences().forGroup("lobby").sendMessage(Component.text("own group"));

        assertEquals(Component.text("own group"), TestNats.next(messages));
        assertTrue(messages.isEmpty());
    }

    @Test
    void serverBroadcastReachesPlayersOfThatServerOnly() throws InterruptedException {
        audiences().forServer("server-2").sendMessage(Component.text("other server"));
        audiences().forServer("server-1").sendMessage(Component.text("own server"));

        assertEquals(Component.text("own server"), TestNats.next(messages));
        assertTrue(messages.isEmpty());
    }

    @Test
    void persistentServerAudienceReachesThePlayersOfThatPersistentServer() throws InterruptedException {
        AudienceApi audience = new AudienceApiImpl(senderConnection, networkId);

        audience.persistentServer("survival").sendMessage(Component.text("other persistent server"));
        audience.persistentServer("lobby").sendMessage(Component.text("own persistent server"));

        assertEquals(Component.text("own persistent server"), TestNats.next(messages));
        assertTrue(messages.isEmpty());
    }

    @Test
    void changingAShownBossBarUpdatesItForThePlayer() throws InterruptedException {
        BossBar bar = BossBar.bossBar(Component.text("boss"), 1f, BossBar.Color.RED, BossBar.Overlay.PROGRESS);
        audiences().forPlayer(ONLINE_PLAYER).showBossBar(bar);
        BossBar shown = TestNats.next(shownBossBars);

        bar.progress(0.5f).addFlag(BossBar.Flag.DARKEN_SCREEN);

        Await.until(
                () -> shown.progress() == 0.5f && shown.hasFlag(BossBar.Flag.DARKEN_SCREEN),
                "the boss bar was updated");
        assertTrue(shownBossBars.isEmpty());
    }

    private RemoteAudience.Builder audiences() {
        return RemoteAudience.builder(senderConnection, networkId);
    }
}
