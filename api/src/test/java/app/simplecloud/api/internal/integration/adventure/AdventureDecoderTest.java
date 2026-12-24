package app.simplecloud.api.internal.integration.adventure;

import app.simplecloud.api.internal.integration.adventure.AdventureDecoder.IdentifiedBossBar;
import app.simplecloud.api.internal.nats.FakeNatsClient;
import build.buf.gen.simplecloud.adventure.v1.SendPlaySoundRequest;
import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.inventory.Book;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.sound.Sound;
import net.kyori.adventure.sound.SoundStop;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.title.Title;
import net.kyori.adventure.title.TitlePart;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.time.Duration;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** Reads back what {@link RemoteAudience} sends. */
class AdventureDecoderTest {

    private static final Key SOUND_KEY = Key.key("minecraft:block.bell.use");

    private final FakeNatsClient natsClient = FakeNatsClient.withoutRequests();
    private final RemoteAudience sender = RemoteAudience.createForPlayer(natsClient, "test-network", UUID.randomUUID());

    @ParameterizedTest
    @EnumSource(value = Sound.Source.class, names = "UI", mode = EnumSource.Mode.EXCLUDE)
    void soundKeepsItsSource(Sound.Source source) throws Exception {
        Sound sound = Sound.sound(SOUND_KEY, source, 0.5f, 1.5f);

        sender.playSound(sound);

        SendPlaySoundRequest request = SendPlaySoundRequest.parseFrom(lastSentData());
        assertEquals(sound, AdventureDecoder.toSound(request.getSound()));
    }

    @ParameterizedTest
    @EnumSource(BossBar.Color.class)
    void bossBarKeepsItsColor(BossBar.Color color) throws Exception {
        BossBar bossBar = BossBar.bossBar(Component.text("Event"), 0.5f, color, BossBar.Overlay.PROGRESS);

        sender.showBossBar(bossBar);

        BossBar decoded = AdventureDecoder.decodeBossBar(lastSentData()).bossBar();
        assertEquals(color, decoded.color());
        assertEquals(Component.text("Event"), decoded.name());
        assertEquals(0.5f, decoded.progress());
    }

    @ParameterizedTest
    @EnumSource(BossBar.Overlay.class)
    void bossBarKeepsItsOverlay(BossBar.Overlay overlay) throws Exception {
        BossBar bossBar = BossBar.bossBar(Component.text("Event"), 0.5f, BossBar.Color.RED, overlay);

        sender.showBossBar(bossBar);

        BossBar decoded = AdventureDecoder.decodeBossBar(lastSentData()).bossBar();
        assertEquals(overlay, decoded.overlay());
    }

    @Test
    void removedBossBar_hasTheIdItWasShownWith() throws Exception {
        BossBar bossBar = BossBar.bossBar(Component.text("Event"), 1f, BossBar.Color.RED, BossBar.Overlay.PROGRESS);

        sender.showBossBar(bossBar);
        IdentifiedBossBar shown = AdventureDecoder.decodeBossBar(lastSentData());
        sender.hideBossBar(bossBar);

        assertEquals(shown.id(), AdventureDecoder.decodeRemovedBossBarId(lastSentData()));
    }

    @Test
    void titleTimesKeepTheirOrder() throws Exception {
        Title.Times times = Title.Times.times(Duration.ofMillis(100), Duration.ofMillis(200), Duration.ofMillis(300));

        sender.sendTitlePart(TitlePart.TIMES, times);

        assertEquals(times, AdventureDecoder.decodeTitleTimes(lastSentData()));
    }

    @Test
    void soundStopKeepsWhatItStops() throws Exception {
        assertSoundStopSurvives(SoundStop.named(SOUND_KEY));
        assertSoundStopSurvives(SoundStop.source(Sound.Source.MUSIC));
        assertSoundStopSurvives(SoundStop.all());
    }

    @Test
    void bookKeepsItsPagesInOrder() throws Exception {
        List<Component> pages = List.of(Component.text("First"), Component.text("Second"));
        Book book = Book.book(Component.text("Title"), Component.text("Author"), pages);

        sender.openBook(book);

        assertEquals(book, AdventureDecoder.decodeBook(lastSentData()));
    }

    private void assertSoundStopSurvives(SoundStop soundStop) throws Exception {
        sender.stopSound(soundStop);
        assertEquals(soundStop, AdventureDecoder.decodeSoundStop(lastSentData()));
    }

    private byte[] lastSentData() {
        return natsClient.published().getLast().getData();
    }
}
