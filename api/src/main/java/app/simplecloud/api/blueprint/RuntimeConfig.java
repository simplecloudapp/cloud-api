package app.simplecloud.api.blueprint;

import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;

import java.util.Map;

/**
 * How the serverhost runs the server process.
 *
 * <p>For {@link RuntimeType#JAVA}, {@code with} takes {@code version} (default {@code 21}), {@code options} for the JVM
 * (default {@code -Dcom.mojang.eula.agree=true}) and {@code args} for the server (default {@code nogui}).
 *
 * @param type how the process is started
 * @param with the settings for the runtime
 */
public record RuntimeConfig(
        @Nullable RuntimeType type, @Nullable Map<String, Object> with) {

    /**
     * @deprecated use {@link #type()}; will be removed in 1.0.0
     */
    @Deprecated(forRemoval = true)
    @ApiStatus.ScheduledForRemoval(inVersion = "1.0.0")
    public @Nullable RuntimeType getType() {
        return type;
    }

    /**
     * @deprecated use {@link #with()}; will be removed in 1.0.0
     */
    @Deprecated(forRemoval = true)
    @ApiStatus.ScheduledForRemoval(inVersion = "1.0.0")
    public @Nullable Map<String, Object> getWith() {
        return with;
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
     * Builds a {@link RuntimeConfig}.
     */
    public static class Builder {
        private @Nullable RuntimeType type;
        private @Nullable Map<String, Object> with;

        /**
         * Sets how the process is started.
         *
         * @param type how the process is started
         * @return this builder
         */
        public Builder type(@Nullable RuntimeType type) {
            this.type = type;
            return this;
        }

        /**
         * Sets the settings for the runtime.
         *
         * @param with the settings for the runtime
         * @return this builder
         */
        public Builder with(@Nullable Map<String, Object> with) {
            this.with = with;
            return this;
        }

        /**
         * Builds the config.
         *
         * @return the config
         */
        public RuntimeConfig build() {
            return new RuntimeConfig(type, with);
        }
    }
}
