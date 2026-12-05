package app.simplecloud.api.group;

import app.simplecloud.api.blueprint.CreateBlueprintRequest;
import java.util.List;
import java.util.Map;
import org.jetbrains.annotations.Nullable;

/**
 * Creates a server group. The name and a source are required. The name must be unique in the network ignoring
 * case, and may only contain letters, digits, {@code -} and {@code _}, up to 100 characters.
 *
 * <p>Fields left null get the same defaults as in the dashboard: {@link GroupServerType#SERVER}, 512 to 1024 MB
 * memory, 50 max players, active, all serverhosts, {@link ScalingMode#SLOTS} with 1 server, the group name as tag
 * and the default workflows. An empty tag list stays empty.
 *
 * <p>When serverhosts run out of memory, groups with a higher priority start their servers first.
 */
public class CreateGroupRequest {
    private final String name;

    @Nullable private GroupServerType type;

    private Integer minMemory;
    private Integer maxMemory;
    private Integer maxPlayers;
    private Boolean active;
    private Integer priority;
    private DeploymentConfig deployment;
    private ScalingConfig scaling;
    private SourceConfig source;
    private CreateBlueprintRequest createBlueprint;
    private WorkflowsConfig workflows;
    private Map<String, Object> properties;
    private List<String> tags;

    /**
     * Creates a request with only a name. Prefer {@link #builder()}.
     *
     * @param name the name of the group
     */
    public CreateGroupRequest(String name) {
        this.name = name;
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
     * Returns the name of the group.
     *
     * @return the name of the group
     */
    public String getName() {
        return name;
    }

    /**
     * Returns the server type, or null if not set.
     *
     * @return the server type, or null if not set
     */
    @Nullable public GroupServerType getType() {
        return type;
    }

    /**
     * Sets the server type.
     *
     * @param type the server type, or null for the default
     * @return this request
     */
    public CreateGroupRequest setType(@Nullable GroupServerType type) {
        this.type = type;
        return this;
    }

    /**
     * Returns the minimum memory of each server in MB, or null if not set.
     *
     * @return the minimum memory of each server in MB, or null if not set
     */
    @Nullable public Integer getMinMemory() {
        return minMemory;
    }

    /**
     * Sets the minimum memory of each server in MB.
     *
     * @param minMemory the minimum memory of each server in MB
     * @return this request
     */
    public CreateGroupRequest setMinMemory(Integer minMemory) {
        this.minMemory = minMemory;
        return this;
    }

    /**
     * Returns the maximum memory of each server in MB, or null if not set.
     *
     * @return the maximum memory of each server in MB, or null if not set
     */
    @Nullable public Integer getMaxMemory() {
        return maxMemory;
    }

    /**
     * Sets the maximum memory of each server in MB.
     *
     * @param maxMemory the maximum memory of each server in MB
     * @return this request
     */
    public CreateGroupRequest setMaxMemory(Integer maxMemory) {
        this.maxMemory = maxMemory;
        return this;
    }

    /**
     * Returns the maximum player count of each server, or null if not set.
     *
     * @return the maximum player count of each server, or null if not set
     */
    @Nullable public Integer getMaxPlayers() {
        return maxPlayers;
    }

    /**
     * Sets the maximum player count of each server.
     *
     * @param maxPlayers the maximum player count of each server
     * @return this request
     */
    public CreateGroupRequest setMaxPlayers(Integer maxPlayers) {
        this.maxPlayers = maxPlayers;
        return this;
    }

    /**
     * Returns whether the controller runs servers for the group, or null if not set.
     *
     * @return whether the controller runs servers for the group, or null if not set
     */
    @Nullable public Boolean getActive() {
        return active;
    }

    /**
     * Sets whether the controller runs servers for the group.
     *
     * @param active whether the controller runs servers for the group, or null for the default
     * @return this request
     */
    public CreateGroupRequest setActive(@Nullable Boolean active) {
        this.active = active;
        return this;
    }

    /**
     * Returns the priority, or null if not set.
     *
     * @return the priority, or null if not set
     */
    @Nullable public Integer getPriority() {
        return priority;
    }

    /**
     * Sets the priority.
     *
     * @param priority the priority, or null for the default
     * @return this request
     */
    public CreateGroupRequest setPriority(@Nullable Integer priority) {
        this.priority = priority;
        return this;
    }

    /**
     * Returns the serverhosts that may run the servers, or null if not set.
     *
     * @return the serverhosts that may run the servers, or null if not set
     */
    @Nullable public DeploymentConfig getDeployment() {
        return deployment;
    }

    /**
     * Sets the serverhosts that may run the servers.
     *
     * @param deployment the serverhosts that may run the servers
     * @return this request
     */
    public CreateGroupRequest setDeployment(DeploymentConfig deployment) {
        this.deployment = deployment;
        return this;
    }

    /**
     * Returns the scaling config, or null if not set.
     *
     * @return the scaling config, or null if not set
     */
    @Nullable public ScalingConfig getScaling() {
        return scaling;
    }

    /**
     * Sets the scaling config.
     *
     * @param scaling the scaling config
     * @return this request
     */
    public CreateGroupRequest setScaling(ScalingConfig scaling) {
        this.scaling = scaling;
        return this;
    }

    /**
     * Returns where the files of new servers come from, or null if not set.
     *
     * @return where the files of new servers come from, or null if not set
     */
    @Nullable public SourceConfig getSource() {
        return source;
    }

    /**
     * Sets where the files of new servers come from.
     *
     * @param source where the files of new servers come from
     * @return this request
     */
    public CreateGroupRequest setSource(SourceConfig source) {
        this.source = source;
        return this;
    }

    /**
     * Returns a blueprint to create together with the group and use as its source, or null if not set.
     *
     * @return a blueprint to create together with the group and use as its source, or null if not set
     */
    @Nullable public CreateBlueprintRequest getCreateBlueprint() {
        return createBlueprint;
    }

    /**
     * Sets a blueprint to create together with the group and use as its source.
     *
     * @param createBlueprint a blueprint to create together with the group and use as its source, or null
     * @return this request
     */
    public CreateGroupRequest setCreateBlueprint(@Nullable CreateBlueprintRequest createBlueprint) {
        this.createBlueprint = createBlueprint;
        return this;
    }

    /**
     * Returns the workflows, or null if not set.
     *
     * @return the workflows, or null if not set
     */
    @Nullable public WorkflowsConfig getWorkflows() {
        return workflows;
    }

    /**
     * Sets the workflows.
     *
     * @param workflows the workflows
     * @return this request
     */
    public CreateGroupRequest setWorkflows(WorkflowsConfig workflows) {
        this.workflows = workflows;
        return this;
    }

    /**
     * Returns the properties, or null if not set.
     *
     * @return the properties, or null if not set
     */
    @Nullable public Map<String, Object> getProperties() {
        return properties;
    }

    /**
     * Sets the properties.
     *
     * @param properties the properties
     * @return this request
     */
    public CreateGroupRequest setProperties(Map<String, Object> properties) {
        this.properties = properties;
        return this;
    }

    /**
     * Returns the tags, or null if not set.
     *
     * @return the tags, or null if not set
     */
    @Nullable public List<String> getTags() {
        return tags;
    }

    /**
     * Sets the tags.
     *
     * @param tags the tags
     * @return this request
     */
    public CreateGroupRequest setTags(List<String> tags) {
        this.tags = tags;
        return this;
    }

    /**
     * Builds a {@link CreateGroupRequest}.
     */
    public static class Builder {
        private String name;
        private GroupServerType type;
        private Integer minMemory;
        private Integer maxMemory;
        private Integer maxPlayers;
        private Boolean active;
        private Integer priority;
        private DeploymentConfig deployment;
        private ScalingConfig scaling;
        private SourceConfig source;
        private CreateBlueprintRequest createBlueprint;
        private WorkflowsConfig workflows;
        private Map<String, Object> properties;
        private List<String> tags;

        /**
         * Sets the name of the group.
         *
         * @param name the name of the group
         * @return this builder
         */
        public Builder name(String name) {
            this.name = name;
            return this;
        }

        /**
         * Sets the server type.
         *
         * @param type the server type
         * @return this builder
         */
        public Builder type(GroupServerType type) {
            this.type = type;
            return this;
        }

        /**
         * Sets the minimum memory of each server in MB.
         *
         * @param minMemory the minimum memory of each server in MB
         * @return this builder
         */
        public Builder minMemory(Integer minMemory) {
            this.minMemory = minMemory;
            return this;
        }

        /**
         * Sets the maximum memory of each server in MB.
         *
         * @param maxMemory the maximum memory of each server in MB
         * @return this builder
         */
        public Builder maxMemory(Integer maxMemory) {
            this.maxMemory = maxMemory;
            return this;
        }

        /**
         * Sets the maximum player count of each server.
         *
         * @param maxPlayers the maximum player count of each server
         * @return this builder
         */
        public Builder maxPlayers(Integer maxPlayers) {
            this.maxPlayers = maxPlayers;
            return this;
        }

        /**
         * Sets whether the controller runs servers for the group.
         *
         * @param active whether the controller runs servers for the group
         * @return this builder
         */
        public Builder active(Boolean active) {
            this.active = active;
            return this;
        }

        /**
         * Sets the priority.
         *
         * @param priority the priority
         * @return this builder
         */
        public Builder priority(Integer priority) {
            this.priority = priority;
            return this;
        }

        /**
         * Sets the serverhosts that may run the servers.
         *
         * @param deployment the serverhosts that may run the servers
         * @return this builder
         */
        public Builder deployment(DeploymentConfig deployment) {
            this.deployment = deployment;
            return this;
        }

        /**
         * Sets the scaling config.
         *
         * @param scaling the scaling config
         * @return this builder
         */
        public Builder scaling(ScalingConfig scaling) {
            this.scaling = scaling;
            return this;
        }

        /**
         * Sets where the files of new servers come from.
         *
         * @param source where the files of new servers come from
         * @return this builder
         */
        public Builder source(SourceConfig source) {
            this.source = source;
            return this;
        }

        /**
         * Sets a blueprint to create together with the group and use as its source.
         *
         * @param createBlueprint a blueprint to create together with the group and use as its source
         * @return this builder
         */
        public Builder createBlueprint(CreateBlueprintRequest createBlueprint) {
            this.createBlueprint = createBlueprint;
            return this;
        }

        /**
         * Sets the workflows.
         *
         * @param workflows the workflows
         * @return this builder
         */
        public Builder workflows(WorkflowsConfig workflows) {
            this.workflows = workflows;
            return this;
        }

        /**
         * Sets the properties.
         *
         * @param properties the properties
         * @return this builder
         */
        public Builder properties(Map<String, Object> properties) {
            this.properties = properties;
            return this;
        }

        /**
         * Sets the tags.
         *
         * @param tags the tags
         * @return this builder
         */
        public Builder tags(List<String> tags) {
            this.tags = tags;
            return this;
        }

        /**
         * Builds the request.
         *
         * @return the request
         */
        public CreateGroupRequest build() {
            if (name == null) {
                throw new IllegalStateException("name is required");
            }

            return new CreateGroupRequest(name)
                    .setType(type)
                    .setMinMemory(minMemory)
                    .setMaxMemory(maxMemory)
                    .setMaxPlayers(maxPlayers)
                    .setActive(active)
                    .setPriority(priority)
                    .setDeployment(deployment)
                    .setScaling(scaling)
                    .setSource(source)
                    .setCreateBlueprint(createBlueprint)
                    .setWorkflows(workflows)
                    .setProperties(properties)
                    .setTags(tags);
        }
    }
}
