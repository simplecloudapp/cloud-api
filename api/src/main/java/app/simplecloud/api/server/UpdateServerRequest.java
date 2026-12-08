package app.simplecloud.api.server;

import java.util.Map;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;

/**
 * Changes a server. Fields left null keep their current value.
 */
public class UpdateServerRequest {
    @Nullable private Integer playerCount;

    @Nullable private ServerState state;

    @Nullable private Map<String, Object> properties;

    @Nullable private Integer minMemory;

    @Nullable private Integer maxMemory;

    @Nullable private Integer maxPlayers;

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
    @Nullable public Integer getPlayerCount() {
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
    @Nullable public ServerState getState() {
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
    @Nullable public Map<String, Object> getProperties() {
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
    @Nullable public Integer getMinMemory() {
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
    @Nullable public Integer getMaxMemory() {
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
    @Nullable public Integer getMaxPlayers() {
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
        private Integer playerCount;
        private ServerState state;
        private Map<String, Object> properties;
        private Integer minMemory;
        private Integer maxMemory;
        private Integer maxPlayers;

        /**
         * @deprecated The player count is never sent with a server update. The controller takes it from the
         *             server's status ping, so this field has no effect. Will be removed in 1.0.0.
         */
        @Deprecated(forRemoval = true)
        @ApiStatus.ScheduledForRemoval(inVersion = "1.0.0")
        public Builder playerCount(Integer playerCount) {
            this.playerCount = playerCount;
            return this;
        }

        /**
         * Sets the new state.
         *
         * @param state the new state
         * @return this builder
         */
        public Builder state(ServerState state) {
            this.state = state;
            return this;
        }

        /**
         * Sets properties, merged by top-level key into the current ones.
         *
         * @param properties the properties to set, merged by top-level key into the current ones
         * @return this builder
         */
        public Builder properties(Map<String, Object> properties) {
            this.properties = properties;
            return this;
        }

        /**
         * Sets the minimum memory in MB.
         *
         * @param minMemory the minimum memory in MB
         * @return this builder
         */
        public Builder minMemory(Integer minMemory) {
            this.minMemory = minMemory;
            return this;
        }

        /**
         * Sets the maximum memory in MB.
         *
         * @param maxMemory the maximum memory in MB
         * @return this builder
         */
        public Builder maxMemory(Integer maxMemory) {
            this.maxMemory = maxMemory;
            return this;
        }

        /**
         * Sets the maximum player count.
         *
         * @param maxPlayers the maximum player count
         * @return this builder
         */
        public Builder maxPlayers(Integer maxPlayers) {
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
