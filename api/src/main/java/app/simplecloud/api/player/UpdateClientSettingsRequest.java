package app.simplecloud.api.player;

import java.util.List;
import org.jetbrains.annotations.Nullable;

/**
 * The client settings to change with
 * {@link PlayerApi#updateClientSettings(java.util.UUID, UpdateClientSettingsRequest)}.
 * Fields left null keep their stored value.
 */
public class UpdateClientSettingsRequest {
    @Nullable private PlayerClientSettings.ChatMode chatMode;

    @Nullable private String locale;

    @Nullable private PlayerClientSettings.MainHand mainHand;

    @Nullable private Integer viewDistance;

    @Nullable private Boolean chatColors;

    @Nullable private Boolean clientListingAllowed;

    @Nullable private List<String> skinParts;

    /**
     * Creates a request that changes nothing. Prefer {@link #builder()}.
     */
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
    @Nullable public PlayerClientSettings.ChatMode getChatMode() {
        return chatMode;
    }

    /**
     * Sets the chat mode.
     *
     * @param chatMode the chat mode, or null to keep the stored value
     */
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
    @Nullable public String getLocale() {
        return locale;
    }

    /**
     * Sets the client language, such as {@code en_us}.
     *
     * @param locale the client language, such as {@code en_us}, or null to keep the stored value
     */
    public void setLocale(@Nullable String locale) {
        this.locale = locale;
    }

    /**
     * Returns the main hand, or null if it is not changed.
     *
     * @return the main hand, or null if it is not changed
     */
    @Nullable public PlayerClientSettings.MainHand getMainHand() {
        return mainHand;
    }

    /**
     * Sets the main hand.
     *
     * @param mainHand the main hand, or null to keep the stored value
     */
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
    @Nullable public Integer getViewDistance() {
        return viewDistance;
    }

    /**
     * Sets the view distance in chunks, between 0 and 32.
     *
     * @param viewDistance the view distance in chunks, between 0 and 32, or null to keep the stored value
     */
    public void setViewDistance(@Nullable Integer viewDistance) {
        this.viewDistance = viewDistance;
    }

    /**
     * Returns whether the client shows chat colors, or null if it is not changed.
     *
     * @return whether the client shows chat colors, or null if it is not changed
     */
    @Nullable public Boolean getChatColors() {
        return chatColors;
    }

    /**
     * Sets whether the client shows chat colors.
     *
     * @param chatColors whether the client shows chat colors, or null to keep the stored value
     */
    public void setChatColors(@Nullable Boolean chatColors) {
        this.chatColors = chatColors;
    }

    /**
     * Returns whether the player may be listed in the server list player sample, or null if it is not changed.
     *
     * @return whether the player may be listed in the server list player sample, or null if it is not changed
     */
    @Nullable public Boolean getClientListingAllowed() {
        return clientListingAllowed;
    }

    /**
     * Sets whether the player may be listed in the server list player sample.
     *
     * @param clientListingAllowed whether the player may be listed in the server list player sample, or null to keep
     *     the stored value
     */
    public void setClientListingAllowed(@Nullable Boolean clientListingAllowed) {
        this.clientListingAllowed = clientListingAllowed;
    }

    /**
     * Returns the visible skin parts, such as {@code CAPE}, or null if it is not changed.
     *
     * @return the visible skin parts, such as {@code CAPE}, or null if it is not changed
     */
    @Nullable public List<String> getSkinParts() {
        return skinParts;
    }

    /**
     * Sets the visible skin parts, such as {@code CAPE}.
     *
     * @param skinParts the visible skin parts, such as {@code CAPE}, or null to keep the stored value
     */
    public void setSkinParts(@Nullable List<String> skinParts) {
        this.skinParts = skinParts == null ? null : List.copyOf(skinParts);
    }

    /**
     * Builds an {@link UpdateClientSettingsRequest}.
     */
    public static class Builder {
        private PlayerClientSettings.ChatMode chatMode;
        private String locale;
        private PlayerClientSettings.MainHand mainHand;
        private Integer viewDistance;
        private Boolean chatColors;
        private Boolean clientListingAllowed;
        private List<String> skinParts;

        /**
         * Sets the chat mode.
         *
         * @param chatMode the chat mode
         * @return this builder
         */
        public Builder chatMode(PlayerClientSettings.ChatMode chatMode) {
            this.chatMode = chatMode;
            return this;
        }

        /**
         * Sets the client language, such as {@code en_us}.
         *
         * @param locale the client language, such as {@code en_us}
         * @return this builder
         */
        public Builder locale(String locale) {
            this.locale = locale;
            return this;
        }

        /**
         * Sets the main hand.
         *
         * @param mainHand the main hand
         * @return this builder
         */
        public Builder mainHand(PlayerClientSettings.MainHand mainHand) {
            this.mainHand = mainHand;
            return this;
        }

        /**
         * Sets the view distance in chunks, between 2 and 32 or 0 for unknown.
         *
         * @param viewDistance the view distance in chunks, between 2 and 32 or 0 for unknown
         * @return this builder
         */
        public Builder viewDistance(Integer viewDistance) {
            this.viewDistance = viewDistance;
            return this;
        }

        /**
         * Sets whether the client shows chat colors.
         *
         * @param chatColors whether the client shows chat colors
         * @return this builder
         */
        public Builder chatColors(Boolean chatColors) {
            this.chatColors = chatColors;
            return this;
        }

        /**
         * Sets whether the player may be listed in the server list player sample.
         *
         * @param clientListingAllowed whether the player may be listed in the server list player sample
         * @return this builder
         */
        public Builder clientListingAllowed(Boolean clientListingAllowed) {
            this.clientListingAllowed = clientListingAllowed;
            return this;
        }

        /**
         * Sets the visible skin parts, such as {@code CAPE}.
         *
         * @param skinParts the visible skin parts, such as {@code CAPE}
         * @return this builder
         */
        public Builder skinParts(List<String> skinParts) {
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
