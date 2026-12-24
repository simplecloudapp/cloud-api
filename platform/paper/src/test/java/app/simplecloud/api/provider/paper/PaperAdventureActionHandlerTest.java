package app.simplecloud.api.provider.paper;

import app.simplecloud.api.internal.integration.adventure.AdventureActionRunner;
import app.simplecloud.api.internal.integration.adventure.RemoteAudience;
import app.simplecloud.api.internal.nats.NatsClient;
import app.simplecloud.api.internal.nats.NatsDispatcher;
import io.nats.client.MessageHandler;
import io.nats.client.impl.NatsMessage;
import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.title.Title;
import net.kyori.adventure.title.TitlePart;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.player.PlayerQuitEvent;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.MockedStatic;

import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class PaperAdventureActionHandlerTest {

    private static final UUID ALICE_ID = UUID.fromString("11111111-1111-1111-1111-111111111111");
    private static final UUID BOB_ID = UUID.fromString("33333333-3333-3333-3333-333333333333");
    private static final UUID PLAYER_ON_ANOTHER_SERVER = UUID.fromString("22222222-2222-2222-2222-222222222222");
    private static final String PLAYER_SUBSCRIPTION = "test-network.adventure.player.*.";
    private static final String SERVER_SUBSCRIPTION = "test-network.adventure.server.server-1.";
    private static final String GROUP_SUBSCRIPTION = "test-network.adventure.group.lobby.";
    private static final Component HELLO = Component.text("Hello");

    private final NatsClient natsClient = mock(NatsClient.class);
    private final AdventureActionRunner actionRunner = new AdventureActionRunner();
    private final Map<String, MessageHandler> handlers = new HashMap<>();
    private final Player alice = mock(Player.class);
    private final Player bob = mock(Player.class);

    private MockedStatic<Bukkit> bukkit;

    @BeforeEach
    void startHandler() {
        when(alice.getUniqueId()).thenReturn(ALICE_ID);
        when(bob.getUniqueId()).thenReturn(BOB_ID);
        bukkit = mockStatic(Bukkit.class);
        bukkit.when(Bukkit::getOnlinePlayers).thenReturn(List.of(alice, bob));
        bukkit.when(() -> Bukkit.getPlayer(ALICE_ID)).thenReturn(alice);

        NatsDispatcher dispatcher = mock(NatsDispatcher.class);
        when(natsClient.openDispatcher()).thenReturn(dispatcher);
        when(dispatcher.subscribe(any(), any())).thenAnswer(call -> {
            handlers.put(call.getArgument(0), call.getArgument(1));
            return null;
        });

        new PaperAdventureActionHandler(natsClient, "test-network", "server-1", "lobby", actionRunner).start();
    }

    @AfterEach
    void releaseBukkit() {
        bukkit.close();
    }

    @Test
    void playerMessage_reachesThePlayerOnThisServer() throws Exception {
        byte[] message = encode(sender -> sender.sendMessage(HELLO));

        deliverToPlayer(ALICE_ID, "message", message);

        verify(alice).sendMessage(HELLO);
        verifyNoInteractions(bob);
    }

    @Test
    void playerMessage_forPlayerOnAnotherServer_isIgnored() throws Exception {
        byte[] message = encode(sender -> sender.sendMessage(HELLO));

        deliverToPlayer(PLAYER_ON_ANOTHER_SERVER, "message", message);

        verifyNoInteractions(alice, bob);
    }

    @Test
    void serverAndGroupMessages_reachAllPlayers() throws Exception {
        byte[] message = encode(sender -> sender.sendMessage(HELLO));

        deliverToServer("message", message);
        deliverToGroup("message", message);

        verify(alice, times(2)).sendMessage(HELLO);
        verify(bob, times(2)).sendMessage(HELLO);
    }

    @Test
    void bossBarForPlayerOnAnotherServer_isNotRemovedByABroadcast() throws Exception {
        BossBar bossBar = BossBar.bossBar(Component.text("Event"), 1f, BossBar.Color.RED, BossBar.Overlay.PROGRESS);
        byte[] show = encode(sender -> sender.showBossBar(bossBar));
        byte[] remove = encode(sender -> sender.hideBossBar(bossBar));

        deliverToPlayer(PLAYER_ON_ANOTHER_SERVER, "bossbar", show);
        deliverToServer("bossbar-remove", remove);

        // The boss bar was never shown here, so there is nothing to hide.
        verify(alice, never()).hideBossBar(any());
        verify(bob, never()).hideBossBar(any());
    }

    @Test
    void bossBarOfAPlayerWhoLeft_isForgotten() throws Exception {
        BossBar bossBar = BossBar.bossBar(Component.text("Event"), 1f, BossBar.Color.RED, BossBar.Overlay.PROGRESS);
        byte[] show = encode(sender -> sender.showBossBar(bossBar));
        byte[] remove = encode(sender -> sender.hideBossBar(bossBar));
        deliverToServer("bossbar", show);

        new PlayerQuitListener(actionRunner).onPlayerQuit(quitOf(alice));

        deliverToServer("bossbar-remove", remove);
        verify(alice, never()).hideBossBar(any());
        verify(bob).hideBossBar(any());
    }

    @Test
    void titleActions_eachChangeOnlyTheirOwnPart() throws Exception {
        Title.Times times = Title.Times.times(Duration.ofMillis(100), Duration.ofMillis(200), Duration.ofMillis(300));
        byte[] titleTimes = encode(sender -> sender.sendTitlePart(TitlePart.TIMES, times));
        byte[] subtitle = encode(sender -> sender.sendTitlePart(TitlePart.SUBTITLE, HELLO));
        byte[] title = encode(sender -> sender.sendTitlePart(TitlePart.TITLE, HELLO));

        deliverToServer("title-times", titleTimes);
        deliverToServer("subtitle", subtitle);
        deliverToServer("title", title);

        for (Player player : List.of(alice, bob)) {
            InOrder inOrder = inOrder(player);
            inOrder.verify(player).sendTitlePart(TitlePart.TIMES, times);
            inOrder.verify(player).sendTitlePart(TitlePart.SUBTITLE, HELLO);
            inOrder.verify(player).sendTitlePart(TitlePart.TITLE, HELLO);
            verify(player, never()).showTitle(any(Title.class));
        }
    }

    private static PlayerQuitEvent quitOf(Player player) {
        PlayerQuitEvent event = mock(PlayerQuitEvent.class);
        when(event.getPlayer()).thenReturn(player);
        return event;
    }

    private void deliverToPlayer(UUID playerId, String action, byte[] data) throws InterruptedException {
        String subject = "test-network.adventure.player." + playerId + "." + action;
        deliver(PLAYER_SUBSCRIPTION + action, subject, data);
    }

    private void deliverToServer(String action, byte[] data) throws InterruptedException {
        String subject = SERVER_SUBSCRIPTION + action;
        deliver(subject, subject, data);
    }

    private void deliverToGroup(String action, byte[] data) throws InterruptedException {
        String subject = GROUP_SUBSCRIPTION + action;
        deliver(subject, subject, data);
    }

    private void deliver(String subscription, String subject, byte[] data) throws InterruptedException {
        NatsMessage message = NatsMessage.builder().subject(subject).data(data).build();
        handlers.get(subscription).onMessage(message);
    }

    /** Returns the data that a remote sender publishes for one action. */
    private static byte[] encode(Consumer<RemoteAudience> action) {
        NatsClient senderNatsClient = mock(NatsClient.class);
        action.accept(RemoteAudience.createForPlayer(senderNatsClient, "test-network", new UUID(0, 1)));

        ArgumentCaptor<byte[]> data = ArgumentCaptor.forClass(byte[].class);
        verify(senderNatsClient).publish(any(), data.capture());
        return data.getValue();
    }
}
