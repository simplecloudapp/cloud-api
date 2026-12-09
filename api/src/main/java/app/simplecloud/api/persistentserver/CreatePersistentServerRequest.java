package app.simplecloud.api.persistentserver;

import app.simplecloud.api.blueprint.CreateBlueprintRequest;
import app.simplecloud.api.group.GroupServerType;
import app.simplecloud.api.group.SourceConfig;
import app.simplecloud.api.group.WorkflowsConfig;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Creates a persistent server. The name follows the same rules as a group name and must not be used by another
 * persistent server.
 *
 * <p>Set a serverhost, the controller can't start the server without one. Other fields left null get the
 * dashboard defaults: {@link GroupServerType#SERVER}, 512 to 1024 MB memory, 50 max players, active, the name as
 * tag and the default workflows. A source is required. An empty tag list stays empty.
 */
public final class CreatePersistentServerRequest {
    private final String name;
    private final @Nullable Integer minMemory;
    private final @Nullable Integer maxMemory;
    private final @Nullable Integer maxPlayers;
    private final @Nullable Boolean active;
    private final @Nullable Integer priority;
    private final @Nullable String serverhostId;
    private final @Nullable GroupServerType type;
    private final @Nullable SourceConfig source;
    private final @Nullable CreateBlueprintRequest createBlueprint;
    private final @Nullable WorkflowsConfig workflows;
    private final @Nullable Map<String, Object> properties;
    private final @Nullable List<String> tags;

    private CreatePersistentServerRequest(Builder builder) {
        this.name = Objects.requireNonNull(builder.name);
        this.minMemory = builder.minMemory;
        this.maxMemory = builder.maxMemory;
        this.maxPlayers = builder.maxPlayers;
        this.active = builder.active;
        this.priority = builder.priority;
        this.serverhostId = builder.serverhostId;
        this.type = builder.type;
        this.source = builder.source;
        this.createBlueprint = builder.createBlueprint;
        this.workflows = builder.workflows;
        this.properties = builder.properties;
        this.tags = builder.tags;
    }

    /**
     * Returns the name of the persistent server.
     *
     * @return the name of the persistent server
     */
    public String getName() {
        return name;
    }

    /**
     * Returns the minimum memory in MB, or null if not set.
     *
     * @return the minimum memory in MB, or null if not set
     */
    public @Nullable Integer getMinMemory() {
        return minMemory;
    }

    /**
     * Returns the maximum memory in MB, or null if not set.
     *
     * @return the maximum memory in MB, or null if not set
     */
    public @Nullable Integer getMaxMemory() {
        return maxMemory;
    }

    /**
     * Returns the maximum player count, or null if not set.
     *
     * @return the maximum player count, or null if not set
     */
    public @Nullable Integer getMaxPlayers() {
        return maxPlayers;
    }

    /**
     * Returns whether the controller keeps the server running, or null if not set.
     *
     * @return whether the controller keeps the server running, or null if not set
     */
    public @Nullable Boolean getActive() {
        return active;
    }

    /**
     * Returns the priority, or null if not set.
     *
     * @return the priority, or null if not set
     */
    public @Nullable Integer getPriority() {
        return priority;
    }

    /**
     * Returns the ID of the serverhost that runs the server, or null if not set.
     *
     * @return the ID of the serverhost that runs the server, or null if not set
     */
    public @Nullable String getServerhostId() {
        return serverhostId;
    }

    /**
     * Returns the server type, or null if not set.
     *
     * @return the server type, or null if not set
     */
    public @Nullable GroupServerType getType() {
        return type;
    }

    /**
     * Returns where the server files come from, or null if not set.
     *
     * @return where the server files come from, or null if not set
     */
    public @Nullable SourceConfig getSource() {
        return source;
    }

    /**
     * Returns a blueprint to create together with the persistent server and use as its source, or null if not set.
     *
     * @return a blueprint to create together with the persistent server and use as its source, or null if not set
     */
    public @Nullable CreateBlueprintRequest getCreateBlueprint() {
        return createBlueprint;
    }

    /**
     * Returns the workflows, or null if not set.
     *
     * @return the workflows, or null if not set
     */
    public @Nullable WorkflowsConfig getWorkflows() {
        return workflows;
    }

    /**
     * Returns the properties, or null if not set.
     *
     * @return the properties, or null if not set
     */
    public @Nullable Map<String, Object> getProperties() {
        return properties;
    }

    /**
     * Returns the tags, or null if not set.
     *
     * @return the tags, or null if not set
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
     * Builds a {@link CreatePersistentServerRequest}.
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
        private @Nullable CreateBlueprintRequest createBlueprint;
        private @Nullable WorkflowsConfig workflows;
        private @Nullable Map<String, Object> properties;
        private @Nullable List<String> tags;

        /**
         * Sets the name of the persistent server.
         *
         * @param name the name of the persistent server
         * @return this builder
         */
        public Builder name(String name) {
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
         * Sets a blueprint to create together with the persistent server and use as its source.
         *
         * @param createBlueprint a blueprint to create together with the persistent server and use as its source
         * @return this builder
         */
        public Builder createBlueprint(@Nullable CreateBlueprintRequest createBlueprint) {
            this.createBlueprint = createBlueprint;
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
         * Sets the properties.
         *
         * @param properties the properties
         * @return this builder
         */
        public Builder properties(@Nullable Map<String, Object> properties) {
            this.properties = properties;
            return this;
        }

        /**
         * Sets the tags.
         *
         * @param tags the tags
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
        public CreatePersistentServerRequest build() {
            if (name == null) {
                throw new IllegalStateException("name is required");
            }
            return new CreatePersistentServerRequest(this);
        }
    }
}
