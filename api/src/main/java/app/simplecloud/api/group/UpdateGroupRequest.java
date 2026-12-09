package app.simplecloud.api.group;

import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Map;

/**
 * Changes a server group. Fields left null keep their current value. Turning {@code active} off stops the
 * servers of the group. Properties are merged into the current ones by top-level key.
 */
public class UpdateGroupRequest {
    private @Nullable String name;

    private @Nullable GroupServerType type;

    private @Nullable Integer minMemory;
    private @Nullable Integer maxMemory;
    private @Nullable Integer maxPlayers;
    private @Nullable Boolean active;
    private @Nullable Integer priority;
    private @Nullable DeploymentConfig deployment;
    private @Nullable ScalingConfig scaling;
    private @Nullable SourceConfig source;
    private @Nullable WorkflowsConfig workflows;
    private @Nullable Map<String, Object> properties;
    private @Nullable List<String> tags;

    /**
     * @deprecated use {@link #builder()}; will be removed in 1.0.0
     */
    @Deprecated(forRemoval = true)
    @ApiStatus.ScheduledForRemoval(inVersion = "1.0.0")
    public UpdateGroupRequest() {}

    /**
     * Creates a builder for a new request.
     *
     * @return a new builder
     */
    public static Builder builder() {
        return new Builder();
    }

    /**
     * Returns the name of the group, or null if it is not changed.
     *
     * @return the name of the group, or null if it is not changed
     */
    public @Nullable String getName() {
        return name;
    }

    /**
     * @deprecated use {@link #builder()}; will be removed in 1.0.0
     */
    @Deprecated(forRemoval = true)
    @ApiStatus.ScheduledForRemoval(inVersion = "1.0.0")
    public UpdateGroupRequest setName(@Nullable String name) {
        this.name = name;
        return this;
    }

    /**
     * Returns the server type, or null if it is not changed.
     *
     * @return the server type, or null if it is not changed
     */
    public @Nullable GroupServerType getType() {
        return type;
    }

    /**
     * @deprecated use {@link #builder()}; will be removed in 1.0.0
     */
    @Deprecated(forRemoval = true)
    @ApiStatus.ScheduledForRemoval(inVersion = "1.0.0")
    public UpdateGroupRequest setType(@Nullable GroupServerType type) {
        this.type = type;
        return this;
    }

    /**
     * Returns the minimum memory of each server in MB, or null if it is not changed.
     *
     * @return the minimum memory of each server in MB, or null if it is not changed
     */
    public @Nullable Integer getMinMemory() {
        return minMemory;
    }

    /**
     * @deprecated use {@link #builder()}; will be removed in 1.0.0
     */
    @Deprecated(forRemoval = true)
    @ApiStatus.ScheduledForRemoval(inVersion = "1.0.0")
    public UpdateGroupRequest setMinMemory(@Nullable Integer minMemory) {
        this.minMemory = minMemory;
        return this;
    }

    /**
     * Returns the maximum memory of each server in MB, or null if it is not changed.
     *
     * @return the maximum memory of each server in MB, or null if it is not changed
     */
    public @Nullable Integer getMaxMemory() {
        return maxMemory;
    }

    /**
     * @deprecated use {@link #builder()}; will be removed in 1.0.0
     */
    @Deprecated(forRemoval = true)
    @ApiStatus.ScheduledForRemoval(inVersion = "1.0.0")
    public UpdateGroupRequest setMaxMemory(@Nullable Integer maxMemory) {
        this.maxMemory = maxMemory;
        return this;
    }

    /**
     * Returns the maximum player count of each server, or null if it is not changed.
     *
     * @return the maximum player count of each server, or null if it is not changed
     */
    public @Nullable Integer getMaxPlayers() {
        return maxPlayers;
    }

    /**
     * @deprecated use {@link #builder()}; will be removed in 1.0.0
     */
    @Deprecated(forRemoval = true)
    @ApiStatus.ScheduledForRemoval(inVersion = "1.0.0")
    public UpdateGroupRequest setMaxPlayers(@Nullable Integer maxPlayers) {
        this.maxPlayers = maxPlayers;
        return this;
    }

    /**
     * Returns whether the controller runs servers for the group, or null if it is not changed.
     *
     * @return whether the controller runs servers for the group, or null if it is not changed
     */
    public @Nullable Boolean getActive() {
        return active;
    }

    /**
     * @deprecated use {@link #builder()}; will be removed in 1.0.0
     */
    @Deprecated(forRemoval = true)
    @ApiStatus.ScheduledForRemoval(inVersion = "1.0.0")
    public UpdateGroupRequest setActive(@Nullable Boolean active) {
        this.active = active;
        return this;
    }

    /**
     * Returns the priority, or null if it is not changed.
     *
     * @return the priority, or null if it is not changed
     */
    public @Nullable Integer getPriority() {
        return priority;
    }

    /**
     * @deprecated use {@link #builder()}; will be removed in 1.0.0
     */
    @Deprecated(forRemoval = true)
    @ApiStatus.ScheduledForRemoval(inVersion = "1.0.0")
    public UpdateGroupRequest setPriority(@Nullable Integer priority) {
        this.priority = priority;
        return this;
    }

    /**
     * Returns the serverhosts that may run the servers, or null if it is not changed.
     *
     * @return the serverhosts that may run the servers, or null if it is not changed
     */
    public @Nullable DeploymentConfig getDeployment() {
        return deployment;
    }

    /**
     * @deprecated use {@link #builder()}; will be removed in 1.0.0
     */
    @Deprecated(forRemoval = true)
    @ApiStatus.ScheduledForRemoval(inVersion = "1.0.0")
    public UpdateGroupRequest setDeployment(@Nullable DeploymentConfig deployment) {
        this.deployment = deployment;
        return this;
    }

    /**
     * Returns the scaling config, or null if it is not changed.
     *
     * @return the scaling config, or null if it is not changed
     */
    public @Nullable ScalingConfig getScaling() {
        return scaling;
    }

    /**
     * @deprecated use {@link #builder()}; will be removed in 1.0.0
     */
    @Deprecated(forRemoval = true)
    @ApiStatus.ScheduledForRemoval(inVersion = "1.0.0")
    public UpdateGroupRequest setScaling(@Nullable ScalingConfig scaling) {
        this.scaling = scaling;
        return this;
    }

    /**
     * Returns where the files of new servers come from, or null if it is not changed.
     *
     * @return where the files of new servers come from, or null if it is not changed
     */
    public @Nullable SourceConfig getSource() {
        return source;
    }

    /**
     * @deprecated use {@link #builder()}; will be removed in 1.0.0
     */
    @Deprecated(forRemoval = true)
    @ApiStatus.ScheduledForRemoval(inVersion = "1.0.0")
    public UpdateGroupRequest setSource(@Nullable SourceConfig source) {
        this.source = source;
        return this;
    }

    /**
     * Returns the workflows, or null if it is not changed.
     *
     * @return the workflows, or null if it is not changed
     */
    public @Nullable WorkflowsConfig getWorkflows() {
        return workflows;
    }

    /**
     * @deprecated use {@link #builder()}; will be removed in 1.0.0
     */
    @Deprecated(forRemoval = true)
    @ApiStatus.ScheduledForRemoval(inVersion = "1.0.0")
    public UpdateGroupRequest setWorkflows(@Nullable WorkflowsConfig workflows) {
        this.workflows = workflows;
        return this;
    }

    /**
     * Returns the properties to merge into the current ones, or null if it is not changed.
     *
     * @return the properties to merge into the current ones, or null if it is not changed
     */
    public @Nullable Map<String, Object> getProperties() {
        return properties;
    }

    /**
     * @deprecated use {@link #builder()}; will be removed in 1.0.0
     */
    @Deprecated(forRemoval = true)
    @ApiStatus.ScheduledForRemoval(inVersion = "1.0.0")
    public UpdateGroupRequest setProperties(@Nullable Map<String, Object> properties) {
        this.properties = properties;
        return this;
    }

    /**
     * Returns the tags, replacing all current ones, or null if it is not changed.
     *
     * @return the tags, replacing all current ones, or null if it is not changed
     */
    public @Nullable List<String> getTags() {
        return tags;
    }

    /**
     * @deprecated use {@link #builder()}; will be removed in 1.0.0
     */
    @Deprecated(forRemoval = true)
    @ApiStatus.ScheduledForRemoval(inVersion = "1.0.0")
    public UpdateGroupRequest setTags(@Nullable List<String> tags) {
        this.tags = tags;
        return this;
    }

    /**
     * Builds an {@link UpdateGroupRequest}.
     */
    public static class Builder {
        private @Nullable String name;
        private @Nullable GroupServerType type;
        private @Nullable Integer minMemory;
        private @Nullable Integer maxMemory;
        private @Nullable Integer maxPlayers;
        private @Nullable Boolean active;
        private @Nullable Integer priority;
        private @Nullable DeploymentConfig deployment;
        private @Nullable ScalingConfig scaling;
        private @Nullable SourceConfig source;
        private @Nullable WorkflowsConfig workflows;
        private @Nullable Map<String, Object> properties;
        private @Nullable List<String> tags;

        /**
         * Sets the name of the group.
         *
         * @param name the name of the group
         * @return this builder
         */
        public Builder name(@Nullable String name) {
            this.name = name;
            return this;
        }

        /**
         * Sets the server type.
         *
         * @param type the server type
         * @return this builder
         */
        public Builder type(@Nullable GroupServerType type) {
            this.type = type;
            return this;
        }

        /**
         * Sets the minimum memory of each server in MB.
         *
         * @param minMemory the minimum memory of each server in MB
         * @return this builder
         */
        public Builder minMemory(@Nullable Integer minMemory) {
            this.minMemory = minMemory;
            return this;
        }

        /**
         * Sets the maximum memory of each server in MB.
         *
         * @param maxMemory the maximum memory of each server in MB
         * @return this builder
         */
        public Builder maxMemory(@Nullable Integer maxMemory) {
            this.maxMemory = maxMemory;
            return this;
        }

        /**
         * Sets the maximum player count of each server.
         *
         * @param maxPlayers the maximum player count of each server
         * @return this builder
         */
        public Builder maxPlayers(@Nullable Integer maxPlayers) {
            this.maxPlayers = maxPlayers;
            return this;
        }

        /**
         * Sets whether the controller runs servers for the group.
         *
         * @param active whether the controller runs servers for the group
         * @return this builder
         */
        public Builder active(@Nullable Boolean active) {
            this.active = active;
            return this;
        }

        /**
         * Sets the priority.
         *
         * @param priority the priority
         * @return this builder
         */
        public Builder priority(@Nullable Integer priority) {
            this.priority = priority;
            return this;
        }

        /**
         * Sets the serverhosts that may run the servers.
         *
         * @param deployment the serverhosts that may run the servers
         * @return this builder
         */
        public Builder deployment(@Nullable DeploymentConfig deployment) {
            this.deployment = deployment;
            return this;
        }

        /**
         * Sets the scaling config.
         *
         * @param scaling the scaling config
         * @return this builder
         */
        public Builder scaling(@Nullable ScalingConfig scaling) {
            this.scaling = scaling;
            return this;
        }

        /**
         * Sets where the files of new servers come from.
         *
         * @param source where the files of new servers come from
         * @return this builder
         */
        public Builder source(@Nullable SourceConfig source) {
            this.source = source;
            return this;
        }

        /**
         * Sets the workflows.
         *
         * @param workflows the workflows
         * @return this builder
         */
        public Builder workflows(@Nullable WorkflowsConfig workflows) {
            this.workflows = workflows;
            return this;
        }

        /**
         * Sets the properties to merge into the current ones.
         *
         * @param properties the properties to merge into the current ones
         * @return this builder
         */
        public Builder properties(@Nullable Map<String, Object> properties) {
            this.properties = properties;
            return this;
        }

        /**
         * Sets the tags, replacing all current ones.
         *
         * @param tags the tags, replacing all current ones
         * @return this builder
         */
        public Builder tags(@Nullable List<String> tags) {
            this.tags = tags;
            return this;
        }

        /**
         * Builds the request.
         *
         * @return the request
         */
        public UpdateGroupRequest build() {
            return new UpdateGroupRequest()
                    .setName(name)
                    .setType(type)
                    .setMinMemory(minMemory)
                    .setMaxMemory(maxMemory)
                    .setMaxPlayers(maxPlayers)
                    .setActive(active)
                    .setPriority(priority)
                    .setDeployment(deployment)
                    .setScaling(scaling)
                    .setSource(source)
                    .setWorkflows(workflows)
                    .setProperties(properties)
                    .setTags(tags);
        }
    }
}
