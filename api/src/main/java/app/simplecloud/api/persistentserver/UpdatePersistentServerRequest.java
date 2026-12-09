package app.simplecloud.api.persistentserver;

import app.simplecloud.api.group.GroupServerType;
import app.simplecloud.api.group.SourceConfig;
import app.simplecloud.api.group.WorkflowsConfig;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Map;

/**
 * Changes a persistent server. Fields left null keep their current value.
 */
public final class UpdatePersistentServerRequest {
    private final @Nullable String name;
    private final @Nullable Integer minMemory;
    private final @Nullable Integer maxMemory;
    private final @Nullable Integer maxPlayers;
    private final @Nullable Boolean active;
    private final @Nullable Integer priority;
    private final @Nullable String serverhostId;
    private final @Nullable GroupServerType type;
    private final @Nullable SourceConfig source;
    private final @Nullable WorkflowsConfig workflows;
    private final @Nullable Map<String, Object> properties;
    private final @Nullable List<String> tags;

    private UpdatePersistentServerRequest(Builder builder) {
        this.name = builder.name;
        this.minMemory = builder.minMemory;
        this.maxMemory = builder.maxMemory;
        this.maxPlayers = builder.maxPlayers;
        this.active = builder.active;
        this.priority = builder.priority;
        this.serverhostId = builder.serverhostId;
        this.type = builder.type;
        this.source = builder.source;
        this.workflows = builder.workflows;
        this.properties = builder.properties;
        this.tags = builder.tags;
    }

    /**
     * Returns the name of the persistent server, or null if it is not changed.
     *
     * @return the name of the persistent server, or null if it is not changed
     */
    public @Nullable String getName() {
        return name;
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
     * Returns the maximum memory in MB, or null if it is not changed.
     *
     * @return the maximum memory in MB, or null if it is not changed
     */
    public @Nullable Integer getMaxMemory() {
        return maxMemory;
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
     * Returns whether the controller keeps the server running, or null if it is not changed.
     *
     * @return whether the controller keeps the server running, or null if it is not changed
     */
    public @Nullable Boolean getActive() {
        return active;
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
     * Returns the ID of the serverhost that runs the server, or null if it is not changed.
     *
     * @return the ID of the serverhost that runs the server, or null if it is not changed
     */
    public @Nullable String getServerhostId() {
        return serverhostId;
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
     * Returns where the server files come from, or null if it is not changed.
     *
     * @return where the server files come from, or null if it is not changed
     */
    public @Nullable SourceConfig getSource() {
        return source;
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
     * Returns the properties to merge into the current ones, or null if it is not changed.
     *
     * @return the properties to merge into the current ones, or null if it is not changed
     */
    public @Nullable Map<String, Object> getProperties() {
        return properties;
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
     * Creates a builder for a new request.
     *
     * @return a new builder
     */
    public static Builder builder() {
        return new Builder();
    }

    /**
     * Builds an {@link UpdatePersistentServerRequest}.
     */
    public static class Builder {
        private @Nullable String name;
        private @Nullable Integer minMemory;
        private @Nullable Integer maxMemory;
        private @Nullable Integer maxPlayers;
        private @Nullable Boolean active;
        private @Nullable Integer priority;
        private @Nullable String serverhostId;
        private @Nullable GroupServerType type;
        private @Nullable SourceConfig source;
        private @Nullable WorkflowsConfig workflows;
        private @Nullable Map<String, Object> properties;
        private @Nullable List<String> tags;

        /**
         * Sets the name of the persistent server.
         *
         * @param name the name of the persistent server
         * @return this builder
         */
        public Builder name(@Nullable String name) {
            this.name = name;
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
         * Sets whether the controller keeps the server running.
         *
         * @param active whether the controller keeps the server running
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
         * Sets the ID of the serverhost that runs the server.
         *
         * @param serverhostId the ID of the serverhost that runs the server
         * @return this builder
         */
        public Builder serverhostId(@Nullable String serverhostId) {
            this.serverhostId = serverhostId;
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
         * Sets where the server files come from.
         *
         * @param source where the server files come from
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
        public UpdatePersistentServerRequest build() {
            return new UpdatePersistentServerRequest(this);
        }
    }
}
