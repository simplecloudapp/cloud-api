package app.simplecloud.api.internal.integration.adventure;

import build.buf.gen.simplecloud.adventure.v1.*;
import com.google.protobuf.InvalidProtocolBufferException;
import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.inventory.Book;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.sound.Sound;
import net.kyori.adventure.sound.SoundStop;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.gson.GsonComponentSerializer;
import net.kyori.adventure.title.Title;

import java.time.Duration;

/**
 * Turns the data of adventure messages into Adventure values.
 * {@link RemoteAudience} writes these messages.
 */
public final class AdventureDecoder {

    /**
     * A boss bar with the ID that later messages use to replace or remove it.
     */
    public record IdentifiedBossBar(String id, BossBar bossBar) {
    }

    private AdventureDecoder() {
    }

    public static Component decodeTitle(byte[] data) throws InvalidProtocolBufferException {
        SendTitleRequest request = SendTitleRequest.parseFrom(data);
        return toComponent(request.getTitle());
    }

    public static Component decodeSubtitle(byte[] data) throws InvalidProtocolBufferException {
        SendSubtitleRequest request = SendSubtitleRequest.parseFrom(data);
        return toComponent(request.getSubtitle());
    }

    public static Title.Times decodeTitleTimes(byte[] data) throws InvalidProtocolBufferException {
        SendTitleTimesRequest request = SendTitleTimesRequest.parseFrom(data);
        TitleTimes times = request.getTimes();
        return Title.Times.times(
                Duration.ofMillis(times.getFadeInMs()),
                Duration.ofMillis(times.getStayMs()),
                Duration.ofMillis(times.getFadeOutMs())
        );
    }

    public static IdentifiedBossBar decodeBossBar(byte[] data) throws InvalidProtocolBufferException {
        SendBossBarRequest request = SendBossBarRequest.parseFrom(data);
        AdventureBossBar protoBossBar = request.getBossBar();
        BossBar bossBar = BossBar.bossBar(
                toComponent(protoBossBar.getTitle()),
                protoBossBar.getProgress(),
                toBossBarColor(protoBossBar.getColor()),
                toBossBarOverlay(protoBossBar.getOverlay())
        );
        return new IdentifiedBossBar(protoBossBar.getId(), bossBar);
    }

    public static String decodeRemovedBossBarId(byte[] data) throws InvalidProtocolBufferException {
        SendBossBarRemoveRequest request = SendBossBarRemoveRequest.parseFrom(data);
        return request.getBossBarId();
    }

    static SoundStop decodeSoundStop(byte[] data) throws InvalidProtocolBufferException {
        SendStopSoundRequest request = SendStopSoundRequest.parseFrom(data);
        if (request.hasSound()) {
            return SoundStop.named(Key.key(request.getSound()));
        }
        if (request.hasSource()) {
            return SoundStop.source(toSoundSource(request.getSource()));
        }
        return SoundStop.all();
    }

    static Book decodeBook(byte[] data) throws InvalidProtocolBufferException {
        SendOpenBookRequest request = SendOpenBookRequest.parseFrom(data);
        AdventureBook protoBook = request.getBook();
        Book.Builder book = Book.builder()
                .title(toComponent(protoBook.getTitle()))
                .author(toComponent(protoBook.getAuthor()));

        for (AdventureComponent page : protoBook.getPagesList()) {
            book.addPage(toComponent(page));
        }
        return book.build();
    }

    static Component toComponent(AdventureComponent component) {
        return GsonComponentSerializer.gson().deserialize(component.getJson());
    }

    static Sound toSound(AdventureSound sound) {
        return Sound.sound(
                Key.key(sound.getSound()),
                toSoundSource(sound.getSource()),
                sound.getVolume(),
                sound.getPitch()
        );
    }

    private static Sound.Source toSoundSource(SoundSource source) {
        return switch (source) {
            case SOUND_SOURCE_MUSIC -> Sound.Source.MUSIC;
            case SOUND_SOURCE_RECORD -> Sound.Source.RECORD;
            case SOUND_SOURCE_WEATHER -> Sound.Source.WEATHER;
            case SOUND_SOURCE_BLOCK -> Sound.Source.BLOCK;
            case SOUND_SOURCE_HOSTILE -> Sound.Source.HOSTILE;
            case SOUND_SOURCE_NEUTRAL -> Sound.Source.NEUTRAL;
            case SOUND_SOURCE_PLAYER -> Sound.Source.PLAYER;
            case SOUND_SOURCE_AMBIENT -> Sound.Source.AMBIENT;
            case SOUND_SOURCE_VOICE -> Sound.Source.VOICE;
            default -> Sound.Source.MASTER;
        };
    }

    private static BossBar.Color toBossBarColor(BossBarColor color) {
        return switch (color) {
            case BOSS_BAR_COLOR_BLUE -> BossBar.Color.BLUE;
            case BOSS_BAR_COLOR_RED -> BossBar.Color.RED;
            case BOSS_BAR_COLOR_GREEN -> BossBar.Color.GREEN;
            case BOSS_BAR_COLOR_YELLOW -> BossBar.Color.YELLOW;
            case BOSS_BAR_COLOR_PURPLE -> BossBar.Color.PURPLE;
            case BOSS_BAR_COLOR_WHITE -> BossBar.Color.WHITE;
            default -> BossBar.Color.PINK;
        };
    }

    private static BossBar.Overlay toBossBarOverlay(BossBarOverlay overlay) {
        return switch (overlay) {
            case BOSS_BAR_OVERLAY_NOTCHED_6 -> BossBar.Overlay.NOTCHED_6;
            case BOSS_BAR_OVERLAY_NOTCHED_10 -> BossBar.Overlay.NOTCHED_10;
            case BOSS_BAR_OVERLAY_NOTCHED_12 -> BossBar.Overlay.NOTCHED_12;
            case BOSS_BAR_OVERLAY_NOTCHED_20 -> BossBar.Overlay.NOTCHED_20;
            default -> BossBar.Overlay.PROGRESS;
        };
    }
}
