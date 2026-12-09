package app.simplecloud.api.group;

import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Which serverhosts may run the servers of a group.
 *
 * @param hosts the hosts the strategy applies to
 * @param strategy whether the hosts are the only allowed ones or the excluded ones
 */
public record DeploymentConfig(
        @Nullable List<DeploymentHost> hosts, @Nullable DeploymentStrategy strategy) {

    public DeploymentConfig {
        hosts = hosts != null ? List.copyOf(hosts) : null;
    }

    /**
     * Returns whether {@link #hosts()} is set.
     *
     * @return true if it is set
     */
    public boolean hasHosts() {
        return hosts != null;
    }

    /**
     * @deprecated use {@link #hosts()}; will be removed in 1.0.0
     */
    @Deprecated(forRemoval = true)
    @ApiStatus.ScheduledForRemoval(inVersion = "1.0.0")
    public DeploymentHost[] getHosts() {
        return hosts != null ? hosts.toArray(DeploymentHost[]::new) : new DeploymentHost[0];
    }

    /**
     * @deprecated use {@link #strategy()}; will be removed in 1.0.0
     */
    @Deprecated(forRemoval = true)
    @ApiStatus.ScheduledForRemoval(inVersion = "1.0.0")
    public @Nullable DeploymentStrategy getStrategy() {
        return strategy;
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
     * Builds a {@link DeploymentConfig}.
     */
    public static class Builder {
        private @Nullable List<DeploymentHost> hosts;
        private @Nullable DeploymentStrategy strategy;

        /**
         * Sets the hosts the strategy applies to.
         *
         * @param hosts the hosts the strategy applies to
         * @return this builder
         */
        public Builder hosts(@Nullable DeploymentHost... hosts) {
            this.hosts = hosts != null ? List.of(hosts) : List.of();
            return this;
        }

        /**
         * Sets the hosts the strategy applies to.
         *
         * @param hosts the hosts the strategy applies to
         * @return this builder
         */
        public Builder hosts(@Nullable List<DeploymentHost> hosts) {
            this.hosts = hosts != null ? hosts : List.of();
            return this;
        }

        /**
         * Sets the deployment strategy.
         *
         * @param strategy the deployment strategy
         * @return this builder
         */
        public Builder strategy(@Nullable DeploymentStrategy strategy) {
            this.strategy = strategy;
            return this;
        }

        /**
         * Builds the config.
         *
         * @return the config
         */
        public DeploymentConfig build() {
            return new DeploymentConfig(hosts, strategy);
        }
    }
}
