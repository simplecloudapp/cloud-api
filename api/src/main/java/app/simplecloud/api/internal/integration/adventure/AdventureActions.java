package app.simplecloud.api.internal.integration.adventure;

import app.simplecloud.api.internal.nats.NatsDispatcher;
import build.buf.gen.simplecloud.adventure.v1.*;
import com.google.protobuf.InvalidProtocolBufferException;
import io.nats.client.MessageHandler;
import net.kyori.adventure.audience.Audience;
import net.kyori.adventure.inventory.Book;
import net.kyori.adventure.sound.Sound;
import net.kyori.adventure.sound.SoundStop;
import net.kyori.adventure.text.Component;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * The adventure actions a server listens for, and those that every platform runs the same way.
 */
public final class AdventureActions {

    private static final List<String> ACTIONS = List.of(
            "message",
            "actionbar",
            "title",
            "subtitle",
            "title-times",
            "clear-title",
            "reset-title",
            "sound",
            "sound-at",
            "stop-sound",
            "bossbar",
            "bossbar-remove",
            "player-list",
            "open-book"
    );

    private AdventureActions() {
    }

    public static void subscribeToPlayers(NatsDispatcher dispatcher, String networkId, MessageHandler handler) {
        subscribeAll(dispatcher, networkId + ".adventure.player.*.", handler);
    }

    public static void subscribeToServer(
            NatsDispatcher dispatcher, String networkId, String serverId, MessageHandler handler
    ) {
        subscribeAll(dispatcher, networkId + ".adventure.server." + serverId + ".", handler);
    }

    public static void subscribeToGroup(
            NatsDispatcher dispatcher, String networkId, String groupName, MessageHandler handler
    ) {
        subscribeAll(dispatcher, networkId + ".adventure.group." + groupName + ".", handler);
    }

    private static void subscribeAll(NatsDispatcher dispatcher, String subjectPrefix, MessageHandler handler) {
        for (String action : ACTIONS) {
            dispatcher.subscribe(subjectPrefix + action, handler);
        }
    }

    /** Returns the player of a {@code {networkId}.adventure.player.{playerId}.{action}} subject. */
    public static Optional<UUID> extractPlayerId(String subject) {
        String[] tokens = subject.split("\\.");
        String playerId = tokens[tokens.length - 2];
        try {
            return Optional.of(UUID.fromString(playerId));
        } catch (IllegalArgumentException notAPlayerId) {
            return Optional.empty();
        }
    }

    /** Returns the last token of the subject. */
    public static String extractAction(String subject) {
        int lastDot = subject.lastIndexOf('.');
        return subject.substring(lastDot + 1);
    }

    /**
     * Runs an action that is the same on every platform. Each platform runs the title, subtitle,
     * title-times, bossbar and bossbar-remove actions itself. This method ignores them.
     */
    public static void executeCommonAction(String action, byte[] data, Audience audience)
            throws InvalidProtocolBufferException {
        switch (action) {
            case "message" -> sendMessage(data, audience);
            case "actionbar" -> sendActionBar(data, audience);
            case "clear-title" -> audience.clearTitle();
            case "reset-title" -> audience.resetTitle();
            case "sound" -> playSound(data, audience);
            case "sound-at" -> playSoundAtCoordinates(data, audience);
            case "stop-sound" -> stopSound(data, audience);
            case "player-list" -> sendPlayerList(data, audience);
            case "open-book" -> openBook(data, audience);
            default -> {
            }
        }
    }

    private static void sendMessage(byte[] data, Audience audience) throws InvalidProtocolBufferException {
        SendMessageRequest request = SendMessageRequest.parseFrom(data);
        Component message = AdventureDecoder.toComponent(request.getMessage());
        audience.sendMessage(message);
    }

    private static void sendActionBar(byte[] data, Audience audience) throws InvalidProtocolBufferException {
        SendActionbarRequest request = SendActionbarRequest.parseFrom(data);
        Component message = AdventureDecoder.toComponent(request.getMessage());
        audience.sendActionBar(message);
    }

    private static void playSound(byte[] data, Audience audience) throws InvalidProtocolBufferException {
        SendPlaySoundRequest request = SendPlaySoundRequest.parseFrom(data);
        Sound sound = AdventureDecoder.toSound(request.getSound());
        audience.playSound(sound);
    }

    private static void playSoundAtCoordinates(byte[] data, Audience audience) throws InvalidProtocolBufferException {
        SendPlaySoundAtCoordinatesRequest request = SendPlaySoundAtCoordinatesRequest.parseFrom(data);
        Sound sound = AdventureDecoder.toSound(request.getSound());
        SoundCoordinates coordinates = request.getCoordinates();
        audience.playSound(sound, coordinates.getX(), coordinates.getY(), coordinates.getZ());
    }

    private static void stopSound(byte[] data, Audience audience) throws InvalidProtocolBufferException {
        SoundStop soundStop = AdventureDecoder.decodeSoundStop(data);
        audience.stopSound(soundStop);
    }

    private static void sendPlayerList(byte[] data, Audience audience) throws InvalidProtocolBufferException {
        SendPlayerListHeaderAndFooterRequest request = SendPlayerListHeaderAndFooterRequest.parseFrom(data);
        Component header = AdventureDecoder.toComponent(request.getHeader());
        Component footer = AdventureDecoder.toComponent(request.getFooter());
        audience.sendPlayerListHeaderAndFooter(header, footer);
    }

    private static void openBook(byte[] data, Audience audience) throws InvalidProtocolBufferException {
        Book book = AdventureDecoder.decodeBook(data);
        audience.openBook(book);
    }
}
