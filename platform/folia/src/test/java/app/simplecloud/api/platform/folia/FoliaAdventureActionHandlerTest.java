package app.simplecloud.api.platform.folia;

import app.simplecloud.api.internal.integration.adventure.AdventureActionRunner;
import app.simplecloud.api.internal.integration.adventure.RemoteAudience;
import app.simplecloud.api.internal.nats.NatsClient;
import app.simplecloud.api.internal.nats.NatsDispatcher;
import io.nats.client.MessageHandler;
import io.nats.client.impl.NatsMessage;
import io.papermc.paper.threadedregions.scheduler.EntityScheduler;
import io.papermc.paper.threadedregions.scheduler.GlobalRegionScheduler;
import io.papermc.paper.threadedregions.scheduler.ScheduledTask;
import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.title.Title;
import net.kyori.adventure.title.TitlePart;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.MockedStatic;

import java.time.Duration;
import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.UUID;
import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.same;
import static org.mockito.Mockito.*;

class FoliaAdventureActionHandlerTest {

    private static final String PLAYER_SUBSCRIPTION = "test-network.adventure.player.*.";
    private static final String SERVER_SUBSCRIPTION = "test-network.adventure.server.server-1.";
    private static final Component HELLO = Component.text("Hello");

    private final JavaPlugin plugin = mock(JavaPlugin.class);
    private final NatsClient natsClient = mock(NatsClient.class);
    private final AdventureActionRunner actionRunner = new AdventureActionRunner();
    private final Map<String, MessageHandler> handlers = new HashMap<>();

    private final Queue<Runnable> globalTasks = new ArrayDeque<>();
    private final Queue<Runnable> aliceTasks = new ArrayDeque<>();
    private final Queue<Runnable> bobTasks = new ArrayDeque<>();
    private final Player alice = playerScheduledOn(aliceTasks);
    private final Player bob = playerScheduledOn(bobTasks);

    private MockedStatic<Bukkit> bukkit;

    @BeforeEach
    void startHandler() {
        GlobalRegionScheduler globalScheduler = mock(GlobalRegionScheduler.class);
        doAnswer(call -> globalTasks.add(call.getArgument(1))).when(globalScheduler).execute(eq(plugin), any());

        UUID aliceId = alice.getUniqueId();
        bukkit = mockStatic(Bukkit.class);
        bukkit.when(Bukkit::getGlobalRegionScheduler).thenReturn(globalScheduler);
        bukkit.when(Bukkit::getOnlinePlayers).thenReturn(List.of(alice, bob));
        bukkit.when(() -> Bukkit.getPlayer(aliceId)).thenReturn(alice);

        NatsDispatcher dispatcher = mock(NatsDispatcher.class);
        when(natsClient.openDispatcher()).thenReturn(dispatcher);
        when(dispatcher.subscribe(any(), any())).thenAnswer(call -> {
            handlers.put(call.getArgument(0), call.getArgument(1));
            return null;
        });

        new FoliaAdventureActionHandler(plugin, natsClient, "test-network", "server-1", "lobby", actionRunner).start();
    }

    @AfterEach
    void releaseBukkit() {
        bukkit.close();
    }

    @Test
    void playerAction_runsOnlyOnThatPlayersScheduler() throws Exception {
        byte[] message = encode(sender -> sender.sendMessage(HELLO));

        deliverToAlice("message", message);
        runAll(globalTasks);

        verify(alice, never()).sendMessage(HELLO);
        assertTrue(bobTasks.isEmpty());

        runAll(aliceTasks);
        verify(alice).sendMessage(HELLO);
    }

    @Test
    void broadcast_runsForEachPlayerOnTheirOwnScheduler() throws Exception {
        byte[] message = encode(sender -> sender.sendMessage(HELLO));

        deliverToServer("message", message);
        runAll(globalTasks);
        runAll(aliceTasks);

        verify(alice).sendMessage(HELLO);
        verify(bob, never()).sendMessage(HELLO);

        runAll(bobTasks);
        verify(bob).sendMessage(HELLO);
    }

    @Test
    void bossBarRemovedForOnePlayer_staysForTheOther() throws Exception {
        BossBar bossBar = BossBar.bossBar(Component.text("Event"), 1f, BossBar.Color.RED, BossBar.Overlay.PROGRESS);
        byte[] show = encode(sender -> sender.showBossBar(bossBar));
        byte[] remove = encode(sender -> sender.hideBossBar(bossBar));

        deliverToServer("bossbar", show);
        runScheduledTasks();
        BossBar aliceBossBar = findShownBossBar(alice);
        BossBar bobBossBar = findShownBossBar(bob);

        deliverToAlice("bossbar-remove", remove);
        runScheduledTasks();
        verify(alice).hideBossBar(same(aliceBossBar));
        verify(bob, never()).hideBossBar(any());

        // Bob's boss bar is still known, so a broadcast can remove it.
        deliverToServer("bossbar-remove", remove);
        runScheduledTasks();
        verify(bob).hideBossBar(same(bobBossBar));
    }

    @Test
    void titleActions_eachChangeOnlyTheirOwnPart() throws Exception {
        Title.Times times = Title.Times.times(Duration.ofMillis(100), Duration.ofMillis(200), Duration.ofMillis(300));
        byte[] titleTimes = encode(sender -> sender.sendTitlePart(TitlePart.TIMES, times));
        byte[] subtitle = encode(sender -> sender.sendTitlePart(TitlePart.SUBTITLE, HELLO));
        byte[] title = encode(sender -> sender.sendTitlePart(TitlePart.TITLE, HELLO));

        deliverToAlice("title-times", titleTimes);
        deliverToAlice("subtitle", subtitle);
        deliverToAlice("title", title);
        runScheduledTasks();

        InOrder inOrder = inOrder(alice);
        inOrder.verify(alice).sendTitlePart(TitlePart.TIMES, times);
        inOrder.verify(alice).sendTitlePart(TitlePart.SUBTITLE, HELLO);
        inOrder.verify(alice).sendTitlePart(TitlePart.TITLE, HELLO);
        // A whole title would clear the parts that were set before.
        verify(alice, never()).showTitle(any(Title.class));
    }

    private void deliverToAlice(String action, byte[] data) throws InterruptedException {
        String subject = "test-network.adventure.player." + alice.getUniqueId() + "." + action;
        deliver(PLAYER_SUBSCRIPTION + action, subject, data);
    }

    private void deliverToServer(String action, byte[] data) throws InterruptedException {
        String subject = SERVER_SUBSCRIPTION + action;
        deliver(subject, subject, data);
    }

    private void deliver(String subscription, String subject, byte[] data) throws InterruptedException {
        NatsMessage message = NatsMessage.builder().subject(subject).data(data).build();
        handlers.get(subscription).onMessage(message);
    }

    private void runScheduledTasks() {
        runAll(globalTasks);
        runAll(aliceTasks);
        runAll(bobTasks);
    }

    private static void runAll(Queue<Runnable> tasks) {
        while (!tasks.isEmpty()) {
            tasks.remove().run();
        }
    }

    /** Returns the data that a remote sender publishes for one action. */
    private static byte[] encode(Consumer<RemoteAudience> action) {
        NatsClient senderNats = mock(NatsClient.class);
        action.accept(RemoteAudience.createForPlayer(senderNats, "test-network", new UUID(0, 1)));

        ArgumentCaptor<byte[]> data = ArgumentCaptor.forClass(byte[].class);
        verify(senderNats).publish(any(), data.capture());
        return data.getValue();
    }

    private static BossBar findShownBossBar(Player player) {
        ArgumentCaptor<BossBar> bossBar = ArgumentCaptor.forClass(BossBar.class);
        verify(player).showBossBar(bossBar.capture());
        return bossBar.getValue();
    }

    private static Player playerScheduledOn(Queue<Runnable> tasks) {
        EntityScheduler scheduler = mock(EntityScheduler.class);
        when(scheduler.run(any(), any(), any())).thenAnswer(call -> {
            Consumer<ScheduledTask> task = call.getArgument(1);
            tasks.add(() -> task.accept(null));
            return null;
        });

        Player player = mock(Player.class);
        when(player.getUniqueId()).thenReturn(UUID.randomUUID());
        when(player.isOnline()).thenReturn(true);
        when(player.getScheduler()).thenReturn(scheduler);
        return player;
    }
}
