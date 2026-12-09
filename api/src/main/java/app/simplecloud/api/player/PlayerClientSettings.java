package app.simplecloud.api.player;

import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Locale;

/**
 * The client settings a player's proxy reported for a session.
 *
 * @param chatMode which chat messages the client shows
 * @param locale the client language, such as {@code en_us}, or null if unknown
 * @param mainHand the hand the player uses as main hand
 * @param viewDistance the client view distance in chunks
 * @param chatColors whether the client shows chat colors
 * @param clientListingAllowed whether the player allows being listed in the server list player sample
 * @param skinParts the visible skin parts, such as {@code CAPE} or {@code JACKET}
 */
public record PlayerClientSettings(
        ChatMode chatMode,
        @Nullable String locale,
        MainHand mainHand,
        int viewDistance,
        boolean chatColors,
        boolean clientListingAllowed,
        List<String> skinParts) {

    public PlayerClientSettings {
        chatMode = chatMode != null ? chatMode : ChatMode.UNKNOWN;
        mainHand = mainHand != null ? mainHand : MainHand.UNKNOWN;
        skinParts = skinParts != null ? List.copyOf(skinParts) : List.of();
    }

    /**
     * @deprecated use {@link #chatMode()}; will be removed in 1.0.0
     */
    @Deprecated(forRemoval = true)
    @ApiStatus.ScheduledForRemoval(inVersion = "1.0.0")
    public ChatMode getChatMode() {
        return chatMode;
    }

    /**
     * @deprecated use {@link #locale()}; will be removed in 1.0.0
     */
    @Deprecated(forRemoval = true)
    @ApiStatus.ScheduledForRemoval(inVersion = "1.0.0")
    public @Nullable String getLocale() {
        return locale;
    }

    /**
     * @deprecated use {@link #mainHand()}; will be removed in 1.0.0
     */
    @Deprecated(forRemoval = true)
    @ApiStatus.ScheduledForRemoval(inVersion = "1.0.0")
    public MainHand getMainHand() {
        return mainHand;
    }

    /**
     * @deprecated use {@link #viewDistance()}; will be removed in 1.0.0
     */
    @Deprecated(forRemoval = true)
    @ApiStatus.ScheduledForRemoval(inVersion = "1.0.0")
    public int getViewDistance() {
        return viewDistance;
    }

    /**
     * @deprecated use {@link #chatColors()}; will be removed in 1.0.0
     */
    @Deprecated(forRemoval = true)
    @ApiStatus.ScheduledForRemoval(inVersion = "1.0.0")
    public boolean hasChatColors() {
        return chatColors;
    }

    /**
     * @deprecated use {@link #clientListingAllowed()}; will be removed in 1.0.0
     */
    @Deprecated(forRemoval = true)
    @ApiStatus.ScheduledForRemoval(inVersion = "1.0.0")
    public boolean isClientListingAllowed() {
        return clientListingAllowed;
    }

    /**
     * @deprecated use {@link #skinParts()}; will be removed in 1.0.0
     */
    @Deprecated(forRemoval = true)
    @ApiStatus.ScheduledForRemoval(inVersion = "1.0.0")
    public List<String> getSkinParts() {
        return skinParts;
    }

    /**
     * Which chat messages the client shows.
     */
    public enum ChatMode {
        ENABLED,
        COMMANDS_ONLY,
        HIDDEN,
        UNKNOWN;

        /**
         * Parses a chat mode with or without the {@code CHAT_MODE_} prefix, ignoring case.
         *
         * @param chatMode the value to parse, or null
         * @return the chat mode, or {@link #UNKNOWN} if the value is null or unknown
         */
        public static ChatMode parse(@Nullable String chatMode) {
            if (chatMode == null) {
                return UNKNOWN;
            }
            try {
                return valueOf(chatMode.toUpperCase(Locale.ROOT).replace("CHAT_MODE_", ""));
            } catch (IllegalArgumentException e) {
                return UNKNOWN;
            }
        }
    }

    /**
     * The hand a player uses as main hand.
     */
    public enum MainHand {
        LEFT,
        RIGHT,
        UNKNOWN;

        /**
         * Parses a main hand with or without the {@code MAIN_HAND_} prefix, ignoring case.
         *
         * @param mainHand the value to parse, or null
         * @return the main hand, or {@link #UNKNOWN} if the value is null or unknown
         */
        public static MainHand parse(@Nullable String mainHand) {
            if (mainHand == null) {
                return UNKNOWN;
            }
            try {
                return valueOf(mainHand.toUpperCase(Locale.ROOT).replace("MAIN_HAND_", ""));
            } catch (IllegalArgumentException e) {
                return UNKNOWN;
            }
        }
    }
}
