package app.simplecloud.api.group;

import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;

/**
 * A serverhost in a {@link DeploymentConfig}.
 *
 * @param name the name of the serverhost
 * @param priority with {@link DeploymentStrategy#WHITELIST}, hosts with a higher priority are tried first
 */
public record DeploymentHost(@Nullable String name, int priority) {

    /**
     * @deprecated use {@link #name()}; will be removed in 1.0.0
     */
    @Deprecated(forRemoval = true)
    @ApiStatus.ScheduledForRemoval(inVersion = "1.0.0")
    public @Nullable String getName() {
        return name;
    }

    /**
     * @deprecated use {@link #priority()}; will be removed in 1.0.0
     */
    @Deprecated(forRemoval = true)
    @ApiStatus.ScheduledForRemoval(inVersion = "1.0.0")
    public int getPriority() {
        return priority;
    }

    /**
     * Creates a builder for a new host.
     *
     * @return a new builder
     */
    public static Builder builder() {
        return new Builder();
    }

    /**
     * Builds a {@link DeploymentHost}.
     */
    public static class Builder {
        private @Nullable String name;
        private int priority;

        /**
         * Sets the name of the serverhost.
         *
         * @param name the name of the serverhost
         * @return this builder
         */
        public Builder name(@Nullable String name) {
            this.name = name;
            return this;
        }

        /**
         * Sets the priority, higher is tried first.
         *
         * @param priority the priority, higher is tried first
         * @return this builder
         */
        public Builder priority(int priority) {
            this.priority = priority;
            return this;
        }

        /**
         * Builds the host.
         *
         * @return the host
         */
        public DeploymentHost build() {
            return new DeploymentHost(name, priority);
        }
    }
}
