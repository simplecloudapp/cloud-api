package app.simplecloud.api.player;

import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * The client settings to change with
 * {@link PlayerApi#updateClientSettings(java.util.UUID, UpdateClientSettingsRequest)}.
 * Fields left null keep their stored value.
 */
public class UpdateClientSettingsRequest {
    private @Nullable PlayerClientSettings.ChatMode chatMode;

    private @Nullable String locale;

    private @Nullable PlayerClientSettings.MainHand mainHand;

    private @Nullable Integer viewDistance;

    private @Nullable Boolean chatColors;

    private @Nullable Boolean clientListingAllowed;

    private @Nullable List<String> skinParts;

    /**
     * @deprecated use {@link #builder()}; will be removed in 1.0.0
     */
    @Deprecated(forRemoval = true)
    @ApiStatus.ScheduledForRemoval(inVersion = "1.0.0")
    public UpdateClientSettingsRequest() {}

    /**
     * Creates a builder for a new request.
     *
     * @return a new builder
     */
    public static Builder builder() {
        return new Builder();
    }

    /**
     * Returns the chat mode, or null if it is not changed.
     *
     * @return the chat mode, or null if it is not changed
     */
    public @Nullable PlayerClientSettings.ChatMode getChatMode() {
        return chatMode;
    }

    /**
     * @deprecated use {@link #builder()}; will be removed in 1.0.0
     */
    @Deprecated(forRemoval = true)
    @ApiStatus.ScheduledForRemoval(inVersion = "1.0.0")
    public void setChatMode(@Nullable PlayerClientSettings.ChatMode chatMode) {
        if (chatMode == PlayerClientSettings.ChatMode.UNKNOWN) {
            throw new IllegalArgumentException("chatMode must not be UNKNOWN");
        }
        this.chatMode = chatMode;
    }

    /**
     * Returns the client language, such as {@code en_us}, or null if it is not changed.
     *
     * @return the client language, such as {@code en_us}, or null if it is not changed
     */
    public @Nullable String getLocale() {
        return locale;
    }

    /**
     * @deprecated use {@link #builder()}; will be removed in 1.0.0
     */
    @Deprecated(forRemoval = true)
    @ApiStatus.ScheduledForRemoval(inVersion = "1.0.0")
    public void setLocale(@Nullable String locale) {
        this.locale = locale;
    }

    /**
     * Returns the main hand, or null if it is not changed.
     *
     * @return the main hand, or null if it is not changed
     */
    public @Nullable PlayerClientSettings.MainHand getMainHand() {
        return mainHand;
    }

    /**
     * @deprecated use {@link #builder()}; will be removed in 1.0.0
     */
    @Deprecated(forRemoval = true)
    @ApiStatus.ScheduledForRemoval(inVersion = "1.0.0")
    public void setMainHand(@Nullable PlayerClientSettings.MainHand mainHand) {
        if (mainHand == PlayerClientSettings.MainHand.UNKNOWN) {
            throw new IllegalArgumentException("mainHand must not be UNKNOWN");
        }
        this.mainHand = mainHand;
    }

    /**
     * Returns the view distance in chunks, between 2 and 32 or 0 for unknown, or null if it is not changed.
     *
     * @return the view distance in chunks, between 2 and 32 or 0 for unknown, or null if it is not changed
     */
    public @Nullable Integer getViewDistance() {
        return viewDistance;
    }

    /**
     * @deprecated use {@link #builder()}; will be removed in 1.0.0
     */
    @Deprecated(forRemoval = true)
    @ApiStatus.ScheduledForRemoval(inVersion = "1.0.0")
    public void setViewDistance(@Nullable Integer viewDistance) {
        this.viewDistance = viewDistance;
    }

    /**
     * Returns whether the client shows chat colors, or null if it is not changed.
     *
     * @return whether the client shows chat colors, or null if it is not changed
     */
    public @Nullable Boolean getChatColors() {
        return chatColors;
    }

    /**
     * @deprecated use {@link #builder()}; will be removed in 1.0.0
     */
    @Deprecated(forRemoval = true)
    @ApiStatus.ScheduledForRemoval(inVersion = "1.0.0")
    public void setChatColors(@Nullable Boolean chatColors) {
        this.chatColors = chatColors;
    }

    /**
     * Returns whether the player may be listed in the server list player sample, or null if it is not changed.
     *
     * @return whether the player may be listed in the server list player sample, or null if it is not changed
     */
    public @Nullable Boolean getClientListingAllowed() {
        return clientListingAllowed;
    }

    /**
     * @deprecated use {@link #builder()}; will be removed in 1.0.0
     */
    @Deprecated(forRemoval = true)
    @ApiStatus.ScheduledForRemoval(inVersion = "1.0.0")
    public void setClientListingAllowed(@Nullable Boolean clientListingAllowed) {
        this.clientListingAllowed = clientListingAllowed;
    }

    /**
     * Returns the visible skin parts, such as {@code CAPE}, or null if it is not changed.
     *
     * @return the visible skin parts, such as {@code CAPE}, or null if it is not changed
     */
    public @Nullable List<String> getSkinParts() {
        return skinParts;
    }

    /**
     * @deprecated use {@link #builder()}; will be removed in 1.0.0
     */
    @Deprecated(forRemoval = true)
    @ApiStatus.ScheduledForRemoval(inVersion = "1.0.0")
    public void setSkinParts(@Nullable List<String> skinParts) {
        this.skinParts = skinParts == null ? null : List.copyOf(skinParts);
    }

    /**
     * Builds an {@link UpdateClientSettingsRequest}.
     */
    public static class Builder {
        private @Nullable PlayerClientSettings.ChatMode chatMode;
        private @Nullable String locale;
        private @Nullable PlayerClientSettings.MainHand mainHand;
        private @Nullable Integer viewDistance;
        private @Nullable Boolean chatColors;
        private @Nullable Boolean clientListingAllowed;
        private @Nullable List<String> skinParts;

        /**
         * Sets the chat mode.
         *
         * @param chatMode the chat mode
         * @return this builder
         */
        public Builder chatMode(@Nullable PlayerClientSettings.ChatMode chatMode) {
            this.chatMode = chatMode;
            return this;
        }

        /**
         * Sets the client language, such as {@code en_us}.
         *
         * @param locale the client language, such as {@code en_us}
         * @return this builder
         */
        public Builder locale(@Nullable String locale) {
            this.locale = locale;
            return this;
        }

        /**
         * Sets the main hand.
         *
         * @param mainHand the main hand
         * @return this builder
         */
        public Builder mainHand(@Nullable PlayerClientSettings.MainHand mainHand) {
            this.mainHand = mainHand;
            return this;
        }

        /**
         * Sets the view distance in chunks, between 2 and 32 or 0 for unknown.
         *
         * @param viewDistance the view distance in chunks, between 2 and 32 or 0 for unknown
         * @return this builder
         */
        public Builder viewDistance(@Nullable Integer viewDistance) {
            this.viewDistance = viewDistance;
            return this;
        }

        /**
         * Sets whether the client shows chat colors.
         *
         * @param chatColors whether the client shows chat colors
         * @return this builder
         */
        public Builder chatColors(@Nullable Boolean chatColors) {
            this.chatColors = chatColors;
            return this;
        }

        /**
         * Sets whether the player may be listed in the server list player sample.
         *
         * @param clientListingAllowed whether the player may be listed in the server list player sample
         * @return this builder
         */
        public Builder clientListingAllowed(@Nullable Boolean clientListingAllowed) {
            this.clientListingAllowed = clientListingAllowed;
            return this;
        }

        /**
         * Sets the visible skin parts, such as {@code CAPE}.
         *
         * @param skinParts the visible skin parts, such as {@code CAPE}
         * @return this builder
         */
        public Builder skinParts(@Nullable List<String> skinParts) {
            this.skinParts = skinParts;
            return this;
        }

        /**
         * Builds the request.
         *
         * @return the request
         */
        public UpdateClientSettingsRequest build() {
            UpdateClientSettingsRequest request = new UpdateClientSettingsRequest();
            request.setChatMode(chatMode);
            request.setLocale(locale);
            request.setMainHand(mainHand);
            request.setViewDistance(viewDistance);
            request.setChatColors(chatColors);
            request.setClientListingAllowed(clientListingAllowed);
            request.setSkinParts(skinParts);
            return request;
        }
    }
}
