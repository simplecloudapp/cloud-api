package app.simplecloud.api.internal.integration.adventure;

import app.simplecloud.api.internal.integration.adventure.AdventureDecoder.IdentifiedBossBar;
import build.buf.gen.simplecloud.adventure.v1.*;
import com.google.protobuf.InvalidProtocolBufferException;
import net.kyori.adventure.audience.Audience;
import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.sound.Sound;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.title.TitlePart;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Runs the adventure actions for the players on this server. It remembers the boss bars each player sees,
 * because a later action names the one to replace or remove only by its ID.
 */
public final class AdventureActionRunner {

    private final Map<BossBarKey, BossBar> shownBossBars = new ConcurrentHashMap<>();

    /** Ignores an action that this version does not know or can't decode. */
    public void run(String action, byte[] data, UUID playerId, Audience player) {
        try {
            decodeAndRun(action, data, playerId, player);
        } catch (Exception ignored) {
        }
    }

    /** Forgets the boss bars of a player who left this server. */
    public void forgetPlayer(UUID playerId) {
        shownBossBars.keySet().removeIf(key -> key.playerId().equals(playerId));
    }

    private void decodeAndRun(
            String action, byte[] data, UUID playerId, Audience player
    ) throws InvalidProtocolBufferException {
        switch (action) {
            case "message" -> sendMessage(data, player);
            case "actionbar" -> sendActionBar(data, player);
            case "title" -> player.sendTitlePart(TitlePart.TITLE, AdventureDecoder.decodeTitle(data));
            case "subtitle" -> player.sendTitlePart(TitlePart.SUBTITLE, AdventureDecoder.decodeSubtitle(data));
            case "title-times" -> player.sendTitlePart(TitlePart.TIMES, AdventureDecoder.decodeTitleTimes(data));
            case "clear-title" -> player.clearTitle();
            case "reset-title" -> player.resetTitle();
            case "sound" -> playSound(data, player);
            case "sound-at" -> playSoundAtCoordinates(data, player);
            case "stop-sound" -> player.stopSound(AdventureDecoder.decodeSoundStop(data));
            case "bossbar" -> showBossBar(data, playerId, player);
            case "bossbar-remove" -> hideBossBar(data, playerId, player);
            case "player-list" -> sendPlayerList(data, player);
            case "open-book" -> player.openBook(AdventureDecoder.decodeBook(data));
            default -> {
            }
        }
    }

    private static void sendMessage(byte[] data, Audience player) throws InvalidProtocolBufferException {
        SendMessageRequest request = SendMessageRequest.parseFrom(data);
        Component message = AdventureDecoder.toComponent(request.getMessage());
        player.sendMessage(message);
    }

    private static void sendActionBar(byte[] data, Audience player) throws InvalidProtocolBufferException {
        SendActionbarRequest request = SendActionbarRequest.parseFrom(data);
        Component message = AdventureDecoder.toComponent(request.getMessage());
        player.sendActionBar(message);
    }

    private static void playSound(byte[] data, Audience player) throws InvalidProtocolBufferException {
        SendPlaySoundRequest request = SendPlaySoundRequest.parseFrom(data);
        Sound sound = AdventureDecoder.toSound(request.getSound());
        player.playSound(sound);
    }

    private static void playSoundAtCoordinates(byte[] data, Audience player) throws InvalidProtocolBufferException {
        SendPlaySoundAtCoordinatesRequest request = SendPlaySoundAtCoordinatesRequest.parseFrom(data);
        Sound sound = AdventureDecoder.toSound(request.getSound());
        SoundCoordinates coordinates = request.getCoordinates();
        player.playSound(sound, coordinates.getX(), coordinates.getY(), coordinates.getZ());
    }

    private void showBossBar(byte[] data, UUID playerId, Audience player) throws InvalidProtocolBufferException {
        IdentifiedBossBar identifiedBossBar = AdventureDecoder.decodeBossBar(data);
        BossBar bossBar = identifiedBossBar.bossBar();
        BossBar oldBossBar = shownBossBars.put(new BossBarKey(playerId, identifiedBossBar.id()), bossBar);
        if (oldBossBar != null) {
            player.hideBossBar(oldBossBar);
        }
        player.showBossBar(bossBar);
    }

    private void hideBossBar(byte[] data, UUID playerId, Audience player) throws InvalidProtocolBufferException {
        String bossBarId = AdventureDecoder.decodeRemovedBossBarId(data);
        BossBar bossBar = shownBossBars.remove(new BossBarKey(playerId, bossBarId));
        if (bossBar != null) {
            player.hideBossBar(bossBar);
        }
    }

    private static void sendPlayerList(byte[] data, Audience player) throws InvalidProtocolBufferException {
        SendPlayerListHeaderAndFooterRequest request = SendPlayerListHeaderAndFooterRequest.parseFrom(data);
        Component header = AdventureDecoder.toComponent(request.getHeader());
        Component footer = AdventureDecoder.toComponent(request.getFooter());
        player.sendPlayerListHeaderAndFooter(header, footer);
    }

    private record BossBarKey(UUID playerId, String bossBarId) {
    }
}
