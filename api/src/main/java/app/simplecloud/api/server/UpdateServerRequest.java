package app.simplecloud.api.server;

import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;

import java.util.Map;

/**
 * Changes a server. Fields left null keep their current value.
 */
public class UpdateServerRequest {
    private @Nullable Integer playerCount;

    private @Nullable ServerState state;

    private @Nullable Map<String, Object> properties;

    private @Nullable Integer minMemory;

    private @Nullable Integer maxMemory;

    private @Nullable Integer maxPlayers;

    /**
     * @deprecated use {@link #builder()}; will be removed in 1.0.0
     */
    @Deprecated(forRemoval = true)
    @ApiStatus.ScheduledForRemoval(inVersion = "1.0.0")
    public UpdateServerRequest() {}

    /**
     * Creates a builder for a new request.
     *
     * @return a new builder
     */
    public static Builder builder() {
        return new Builder();
    }

    /**
     * @deprecated The player count is never sent with a server update. The controller takes it from the
     *             server's status ping, so this field has no effect. Will be removed in 1.0.0.
     */
    @Deprecated(forRemoval = true)
    @ApiStatus.ScheduledForRemoval(inVersion = "1.0.0")
    public @Nullable Integer getPlayerCount() {
        return playerCount;
    }

    /**
     * @deprecated The player count is never sent with a server update. The controller takes it from the
     *             server's status ping, so this field has no effect. Will be removed in 1.0.0.
     */
    @Deprecated(forRemoval = true)
    @ApiStatus.ScheduledForRemoval(inVersion = "1.0.0")
    public void setPlayerCount(@Nullable Integer playerCount) {
        this.playerCount = playerCount;
    }

    /**
     * Returns the new state, or null if it is not changed.
     *
     * @return the new state, or null if it is not changed
     */
    public @Nullable ServerState getState() {
        return state;
    }

    /**
     * @deprecated use {@link #builder()}; will be removed in 1.0.0
     */
    @Deprecated(forRemoval = true)
    @ApiStatus.ScheduledForRemoval(inVersion = "1.0.0")
    public void setState(@Nullable ServerState state) {
        this.state = state;
    }

    /**
     * Returns the properties to set, merged by top-level key into the current ones, or null if it is not changed.
     *
     * @return the properties to set, merged by top-level key into the current ones, or null if it is not changed
     */
    public @Nullable Map<String, Object> getProperties() {
        return properties;
    }

    /**
     * @deprecated use {@link #builder()}; will be removed in 1.0.0
     */
    @Deprecated(forRemoval = true)
    @ApiStatus.ScheduledForRemoval(inVersion = "1.0.0")
    public void setProperties(@Nullable Map<String, Object> properties) {
        this.properties = properties;
    }

    /**
     * Returns the minimum memory in MB, or null if it is not changed.
     *
     * @return the minimum memory in MB, or null if it is not changed
     */
    public @Nullable Integer getMinMemory() {
        return minMemory;
    }

    /**
     * @deprecated use {@link #builder()}; will be removed in 1.0.0
     */
    @Deprecated(forRemoval = true)
    @ApiStatus.ScheduledForRemoval(inVersion = "1.0.0")
    public void setMinMemory(@Nullable Integer minMemory) {
        this.minMemory = minMemory;
    }

    /**
     * Returns the maximum memory in MB, or null if it is not changed.
     *
     * @return the maximum memory in MB, or null if it is not changed
     */
    public @Nullable Integer getMaxMemory() {
        return maxMemory;
    }

    /**
     * @deprecated use {@link #builder()}; will be removed in 1.0.0
     */
    @Deprecated(forRemoval = true)
    @ApiStatus.ScheduledForRemoval(inVersion = "1.0.0")
    public void setMaxMemory(@Nullable Integer maxMemory) {
        this.maxMemory = maxMemory;
    }

    /**
     * Returns the maximum player count, or null if it is not changed.
     *
     * @return the maximum player count, or null if it is not changed
     */
    public @Nullable Integer getMaxPlayers() {
        return maxPlayers;
    }

    /**
     * @deprecated use {@link #builder()}; will be removed in 1.0.0
     */
    @Deprecated(forRemoval = true)
    @ApiStatus.ScheduledForRemoval(inVersion = "1.0.0")
    public void setMaxPlayers(@Nullable Integer maxPlayers) {
        this.maxPlayers = maxPlayers;
    }

    /**
     * Builds an {@link UpdateServerRequest}.
     */
    public static class Builder {
        private @Nullable Integer playerCount;
        private @Nullable ServerState state;
        private @Nullable Map<String, Object> properties;
        private @Nullable Integer minMemory;
        private @Nullable Integer maxMemory;
        private @Nullable Integer maxPlayers;

        /**
         * @deprecated The player count is never sent with a server update. The controller takes it from the
         *             server's status ping, so this field has no effect. Will be removed in 1.0.0.
         */
        @Deprecated(forRemoval = true)
        @ApiStatus.ScheduledForRemoval(inVersion = "1.0.0")
        public Builder playerCount(@Nullable Integer playerCount) {
            this.playerCount = playerCount;
            return this;
        }

        /**
         * Sets the new state.
         *
         * @param state the new state
         * @return this builder
         */
        public Builder state(@Nullable ServerState state) {
            this.state = state;
            return this;
        }

        /**
         * Sets properties, merged by top-level key into the current ones.
         *
         * @param properties the properties to set, merged by top-level key into the current ones
         * @return this builder
         */
        public Builder properties(@Nullable Map<String, Object> properties) {
            this.properties = properties;
            return this;
        }

        /**
         * Sets the minimum memory in MB.
         *
         * @param minMemory the minimum memory in MB
         * @return this builder
         */
        public Builder minMemory(@Nullable Integer minMemory) {
            this.minMemory = minMemory;
            return this;
        }

        /**
         * Sets the maximum memory in MB.
         *
         * @param maxMemory the maximum memory in MB
         * @return this builder
         */
        public Builder maxMemory(@Nullable Integer maxMemory) {
            this.maxMemory = maxMemory;
            return this;
        }

        /**
         * Sets the maximum player count.
         *
         * @param maxPlayers the maximum player count
         * @return this builder
         */
        public Builder maxPlayers(@Nullable Integer maxPlayers) {
            this.maxPlayers = maxPlayers;
            return this;
        }

        /**
         * Builds the request.
         *
         * @return the request
         */
        public UpdateServerRequest build() {
            UpdateServerRequest request = new UpdateServerRequest();
            request.setPlayerCount(playerCount);
            request.setState(state);
            request.setProperties(properties);
            request.setMinMemory(minMemory);
            request.setMaxMemory(maxMemory);
            request.setMaxPlayers(maxPlayers);
            return request;
        }
    }
}
