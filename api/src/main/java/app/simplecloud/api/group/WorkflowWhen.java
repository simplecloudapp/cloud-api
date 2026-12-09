package app.simplecloud.api.group;

import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * The workflows that run on server lifecycle changes.
 *
 * @param start the workflows that run when a server starts
 * @param stop the workflows that run when a server stops
 */
public record WorkflowWhen(
        @Nullable List<String> start, @Nullable List<String> stop) {

    /**
     * @deprecated use {@link #start()}; will be removed in 1.0.0
     */
    @Deprecated(forRemoval = true)
    @ApiStatus.ScheduledForRemoval(inVersion = "1.0.0")
    public @Nullable List<String> getStart() {
        return start;
    }

    /**
     * @deprecated use {@link #stop()}; will be removed in 1.0.0
     */
    @Deprecated(forRemoval = true)
    @ApiStatus.ScheduledForRemoval(inVersion = "1.0.0")
    public @Nullable List<String> getStop() {
        return stop;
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
     * Builds a {@link WorkflowWhen}.
     */
    public static class Builder {
        private @Nullable List<String> start;
        private @Nullable List<String> stop;

        /**
         * Sets the workflows that run when a server starts.
         *
         * @param start the workflows that run when a server starts
         * @return this builder
         */
        public Builder start(@Nullable List<String> start) {
            this.start = start;
            return this;
        }

        /**
         * Sets the workflows that run when a server stops.
         *
         * @param stop the workflows that run when a server stops
         * @return this builder
         */
        public Builder stop(@Nullable List<String> stop) {
            this.stop = stop;
            return this;
        }

        /**
         * Builds the config.
         *
         * @return the config
         */
        public WorkflowWhen build() {
            return new WorkflowWhen(start, stop);
        }
    }
}
