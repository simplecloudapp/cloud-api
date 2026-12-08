package app.simplecloud.api.group;

import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;

/**
 * When the controller stops servers of a group that are no longer needed.
 *
 * @param idleTime how long a server must be unused before it is stopped, such as {@code 3m}
 * @param ignorePlayers whether servers with players on them may be stopped too
 */
public record ScaleDownConfig(
        @Nullable String idleTime, @Nullable Boolean ignorePlayers) {

    /**
     * Returns whether {@link #ignorePlayers()} is set.
     *
     * @return true if it is set
     */
    public boolean hasIgnorePlayers() {
        return ignorePlayers != null;
    }

    /**
     * @deprecated use {@link #idleTime()}; will be removed in 1.0.0
     */
    @Deprecated(forRemoval = true)
    @ApiStatus.ScheduledForRemoval(inVersion = "1.0.0")
    public @Nullable String getIdleTime() {
        return idleTime;
    }

    /**
     * @deprecated use {@link #ignorePlayers()}; will be removed in 1.0.0
     */
    @Deprecated(forRemoval = true)
    @ApiStatus.ScheduledForRemoval(inVersion = "1.0.0")
    public boolean isIgnorePlayers() {
        return Boolean.TRUE.equals(ignorePlayers);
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
     * Builds a {@link ScaleDownConfig}.
     */
    public static class Builder {
        private @Nullable String idleTime;
        private @Nullable Boolean ignorePlayers;

        /**
         * Sets how long a server must be unused before it is stopped, such as {@code 3m}.
         *
         * @param idleTime how long a server must be unused before it is stopped, such as {@code 3m}
         * @return this builder
         */
        public Builder idleTime(@Nullable String idleTime) {
            this.idleTime = idleTime;
            return this;
        }

        /**
         * Sets whether servers with players may be stopped.
         *
         * @param ignorePlayers whether servers with players may be stopped
         * @return this builder
         */
        public Builder ignorePlayers(boolean ignorePlayers) {
            this.ignorePlayers = ignorePlayers;
            return this;
        }

        /**
         * Builds the config.
         *
         * @return the config
         */
        public ScaleDownConfig build() {
            return new ScaleDownConfig(idleTime, ignorePlayers);
        }
    }
}
