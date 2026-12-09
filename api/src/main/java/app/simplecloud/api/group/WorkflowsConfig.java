package app.simplecloud.api.group;

import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * The workflows of a group or persistent server.
 *
 * @param manual the workflows that only run when started by hand
 * @param when the workflows that run when a server starts or stops
 */
public record WorkflowsConfig(
        @Nullable List<String> manual, @Nullable WorkflowWhen when) {

    /**
     * @deprecated use {@link #manual()}; will be removed in 1.0.0
     */
    @Deprecated(forRemoval = true)
    @ApiStatus.ScheduledForRemoval(inVersion = "1.0.0")
    public @Nullable List<String> getManual() {
        return manual;
    }

    /**
     * @deprecated use {@link #when()}; will be removed in 1.0.0
     */
    @Deprecated(forRemoval = true)
    @ApiStatus.ScheduledForRemoval(inVersion = "1.0.0")
    public @Nullable WorkflowWhen getWhen() {
        return when;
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
     * Builds a {@link WorkflowsConfig}.
     */
    public static class Builder {
        private @Nullable List<String> manual;
        private @Nullable WorkflowWhen when;

        /**
         * Sets the workflows that only run when started by hand.
         *
         * @param manual the workflows that only run when started by hand
         * @return this builder
         */
        public Builder manual(@Nullable List<String> manual) {
            this.manual = manual;
            return this;
        }

        /**
         * Sets the workflows that run when a server starts or stops.
         *
         * @param when the workflows that run when a server starts or stops
         * @return this builder
         */
        public Builder when(@Nullable WorkflowWhen when) {
            this.when = when;
            return this;
        }

        /**
         * Builds the config.
         *
         * @return the config
         */
        public WorkflowsConfig build() {
            return new WorkflowsConfig(manual, when);
        }
    }
}
