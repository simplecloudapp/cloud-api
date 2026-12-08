package app.simplecloud.api.group;

import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;

/**
 * How the controller scales a group. Null fields are not set.
 *
 * @param availableSlots the free player slots to keep with {@link ScalingMode#SLOTS}, up to 1,000,000
 * @param maxServers the most servers the group may have, 1 to 1000
 * @param minServers the fewest servers to keep, 0 to 1000; with {@link ScalingMode#PLAYERS} the number of free
 *     servers to keep
 * @param playerThreshold with {@link ScalingMode#PLAYERS}, the share of {@code maxPlayers} from which a server no
 *     longer counts as free, such as {@code 0.8}; must be greater than 0 and at most 1, where 1 turns it off
 * @param scaleDown when the controller stops servers again
 * @param scalingMode how the controller decides when to start new servers
 */
public record ScalingConfig(
        @Nullable Integer availableSlots,
        @Nullable Integer maxServers,
        @Nullable Integer minServers,
        @Nullable Double playerThreshold,
        @Nullable ScaleDownConfig scaleDown,
        @Nullable ScalingMode scalingMode) {

    /**
     * Returns whether {@link #availableSlots()} is set.
     *
     * @return true if it is set
     */
    public boolean hasAvailableSlots() {
        return availableSlots != null;
    }

    /**
     * Returns whether {@link #maxServers()} is set.
     *
     * @return true if it is set
     */
    public boolean hasMaxServers() {
        return maxServers != null;
    }

    /**
     * Returns whether {@link #minServers()} is set.
     *
     * @return true if it is set
     */
    public boolean hasMinServers() {
        return minServers != null;
    }

    /**
     * Returns whether {@link #playerThreshold()} is set.
     *
     * @return true if it is set
     */
    public boolean hasPlayerThreshold() {
        return playerThreshold != null;
    }

    /**
     * @deprecated use {@link #availableSlots()}; will be removed in 1.0.0
     */
    @Deprecated(forRemoval = true)
    @ApiStatus.ScheduledForRemoval(inVersion = "1.0.0")
    public int getAvailableSlots() {
        return availableSlots != null ? availableSlots : 0;
    }

    /**
     * @deprecated use {@link #maxServers()}; will be removed in 1.0.0
     */
    @Deprecated(forRemoval = true)
    @ApiStatus.ScheduledForRemoval(inVersion = "1.0.0")
    public int getMaxServers() {
        return maxServers != null ? maxServers : 0;
    }

    /**
     * @deprecated use {@link #minServers()}; will be removed in 1.0.0
     */
    @Deprecated(forRemoval = true)
    @ApiStatus.ScheduledForRemoval(inVersion = "1.0.0")
    public int getMinServers() {
        return minServers != null ? minServers : 0;
    }

    /**
     * @deprecated use {@link #playerThreshold()}; will be removed in 1.0.0
     */
    @Deprecated(forRemoval = true)
    @ApiStatus.ScheduledForRemoval(inVersion = "1.0.0")
    public double getPlayerThreshold() {
        return playerThreshold != null ? playerThreshold : 0;
    }

    /**
     * @deprecated use {@link #scaleDown()}; will be removed in 1.0.0
     */
    @Deprecated(forRemoval = true)
    @ApiStatus.ScheduledForRemoval(inVersion = "1.0.0")
    public @Nullable ScaleDownConfig getScaleDown() {
        return scaleDown;
    }

    /**
     * @deprecated use {@link #scalingMode()}; will be removed in 1.0.0
     */
    @Deprecated(forRemoval = true)
    @ApiStatus.ScheduledForRemoval(inVersion = "1.0.0")
    public @Nullable ScalingMode getScalingMode() {
        return scalingMode;
    }

    /**
     * Creates a builder for a new config.
     *
     * @return a new builder
     */
    public static Builder builder() {
        return new Builder();
    }

    /**
     * Builds a {@link ScalingConfig}.
     */
    public static class Builder {
        private @Nullable Integer availableSlots;
        private @Nullable Integer maxServers;
        private @Nullable Integer minServers;
        private @Nullable Double playerThreshold;
        private @Nullable ScaleDownConfig scaleDown;
        private @Nullable ScalingMode scalingMode;

        /**
         * Sets the free player slots to keep with {@link ScalingMode#SLOTS}.
         *
         * @param availableSlots the free player slots to keep with {@link ScalingMode#SLOTS}
         * @return this builder
         */
        public Builder availableSlots(int availableSlots) {
            this.availableSlots = availableSlots;
            return this;
        }

        /**
         * Sets the most servers the group may have.
         *
         * @param maxServers the most servers the group may have
         * @return this builder
         */
        public Builder maxServers(int maxServers) {
            this.maxServers = maxServers;
            return this;
        }

        /**
         * Sets the fewest servers to keep.
         *
         * @param minServers the fewest servers to keep
         * @return this builder
         */
        public Builder minServers(int minServers) {
            this.minServers = minServers;
            return this;
        }

        /**
         * Sets the share of max players from which a server no longer counts as free.
         *
         * @param playerThreshold the share of max players from which a server no longer counts as free
         * @return this builder
         */
        public Builder playerThreshold(double playerThreshold) {
            this.playerThreshold = playerThreshold;
            return this;
        }

        /**
         * Sets when servers are stopped again.
         *
         * @param scaleDown when servers are stopped again
         * @return this builder
         */
        public Builder scaleDown(@Nullable ScaleDownConfig scaleDown) {
            this.scaleDown = scaleDown;
            return this;
        }

        /**
         * Sets the scaling mode.
         *
         * @param scalingMode the scaling mode
         * @return this builder
         */
        public Builder scalingMode(@Nullable ScalingMode scalingMode) {
            this.scalingMode = scalingMode;
            return this;
        }

        /**
         * Builds the config.
         *
         * @return the config
         */
        public ScalingConfig build() {
            return new ScalingConfig(availableSlots, maxServers, minServers, playerThreshold, scaleDown, scalingMode);
        }
    }
}
