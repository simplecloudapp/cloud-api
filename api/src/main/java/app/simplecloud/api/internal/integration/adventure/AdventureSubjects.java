package app.simplecloud.api.internal.integration.adventure;

import app.simplecloud.api.internal.nats.NatsDispatcher;
import io.nats.client.MessageHandler;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * The NATS subjects of adventure actions. The last token of each subject is the action.
 */
public final class AdventureSubjects {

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

    private AdventureSubjects() {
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

    /** Returns the start of every subject for one player. Only the action is missing. */
    static String getPlayerSubjectPrefix(String networkId, UUID playerId) {
        return networkId + ".adventure.player." + playerId + ".";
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
}
