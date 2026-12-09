package app.simplecloud.api.blueprint;

import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Changes a blueprint. Fields left null keep their current value.
 */
public final class UpdateBlueprintRequest {
    private final @Nullable String name;
    private final @Nullable String configurator;
    private final @Nullable String minecraftVersion;
    private final @Nullable RuntimeConfig runtimeConfig;
    private final @Nullable String serverSoftware;
    private final @Nullable String serverUrl;
    private final @Nullable String softwareVersion;
    private final @Nullable List<String> workflowSteps;

    private UpdateBlueprintRequest(Builder builder) {
        this.name = builder.name;
        this.configurator = builder.configurator;
        this.minecraftVersion = builder.minecraftVersion;
        this.runtimeConfig = builder.runtimeConfig;
        this.serverSoftware = builder.serverSoftware;
        this.serverUrl = builder.serverUrl;
        this.softwareVersion = builder.softwareVersion;
        this.workflowSteps = builder.workflowSteps;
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
     * Returns the name of the blueprint, or null if it is not changed.
     *
     * @return the name of the blueprint, or null if it is not changed
     */
    public @Nullable String getName() {
        return name;
    }

    /**
     * Returns the configurator that sets up the server files, or null if it is not changed.
     *
     * @return the configurator that sets up the server files, or null if it is not changed
     */
    public @Nullable String getConfigurator() {
        return configurator;
    }

    /**
     * Returns the Minecraft version, such as {@code 1.21.4}, or null if it is not changed.
     *
     * @return the Minecraft version, such as {@code 1.21.4}, or null if it is not changed
     */
    public @Nullable String getMinecraftVersion() {
        return minecraftVersion;
    }

    /**
     * Returns how the server process is run, or null if it is not changed.
     *
     * @return how the server process is run, or null if it is not changed
     */
    public @Nullable RuntimeConfig getRuntimeConfig() {
        return runtimeConfig;
    }

    /**
     * Returns the server software, such as {@code paper}, or null if it is not changed.
     *
     * @return the server software, such as {@code paper}, or null if it is not changed
     */
    public @Nullable String getServerSoftware() {
        return serverSoftware;
    }

    /**
     * Returns the download URL of the server software, or null if it is not changed.
     *
     * @return the download URL of the server software, or null if it is not changed
     */
    public @Nullable String getServerUrl() {
        return serverUrl;
    }

    /**
     * Returns the version of the server software, or null if it is not changed.
     *
     * @return the version of the server software, or null if it is not changed
     */
    public @Nullable String getSoftwareVersion() {
        return softwareVersion;
    }

    /**
     * Returns the workflow steps that prepare the server files, or null if it is not changed.
     *
     * @return the workflow steps that prepare the server files, or null if it is not changed
     */
    public @Nullable List<String> getWorkflowSteps() {
        return workflowSteps;
    }

    /**
     * Builds an {@link UpdateBlueprintRequest}.
     */
    public static class Builder {
        private @Nullable String name;
        private @Nullable String configurator;
        private @Nullable String minecraftVersion;
        private @Nullable RuntimeConfig runtimeConfig;
        private @Nullable String serverSoftware;
        private @Nullable String serverUrl;
        private @Nullable String softwareVersion;
        private @Nullable List<String> workflowSteps;

        /**
         * Sets the name of the blueprint.
         *
         * @param name the name of the blueprint
         * @return this builder
         */
        public Builder name(@Nullable String name) {
            this.name = name;
            return this;
        }

        /**
         * Sets the configurator that sets up the server files.
         *
         * @param configurator the configurator that sets up the server files
         * @return this builder
         */
        public Builder configurator(@Nullable String configurator) {
            this.configurator = configurator;
            return this;
        }

        /**
         * Sets the Minecraft version, such as {@code 1.21.4}.
         *
         * @param minecraftVersion the Minecraft version, such as {@code 1.21.4}
         * @return this builder
         */
        public Builder minecraftVersion(@Nullable String minecraftVersion) {
            this.minecraftVersion = minecraftVersion;
            return this;
        }

        /**
         * Sets how the server process is run. This replaces the whole runtime config, keys missing in {@code with}
         * are removed. The type is required.
         *
         * @param runtimeConfig the new runtime config
         * @return this builder
         */
        public Builder runtimeConfig(@Nullable RuntimeConfig runtimeConfig) {
            this.runtimeConfig = runtimeConfig;
            return this;
        }

        /**
         * Sets the server software, such as {@code paper}.
         *
         * @param serverSoftware the server software, such as {@code paper}
         * @return this builder
         */
        public Builder serverSoftware(@Nullable String serverSoftware) {
            this.serverSoftware = serverSoftware;
            return this;
        }

        /**
         * Sets the download URL of the server software.
         *
         * @param serverUrl the download URL of the server software
         * @return this builder
         */
        public Builder serverUrl(@Nullable String serverUrl) {
            this.serverUrl = serverUrl;
            return this;
        }

        /**
         * Sets the version of the server software.
         *
         * @param softwareVersion the version of the server software
         * @return this builder
         */
        public Builder softwareVersion(@Nullable String softwareVersion) {
            this.softwareVersion = softwareVersion;
            return this;
        }

        /**
         * Replaces all workflow steps. An empty list removes them.
         *
         * @param workflowSteps the new workflow steps
         * @return this builder
         */
        public Builder workflowSteps(@Nullable List<String> workflowSteps) {
            this.workflowSteps = workflowSteps;
            return this;
        }

        /**
         * Builds the request.
         *
         * @return the request
         */
        public UpdateBlueprintRequest build() {
            return new UpdateBlueprintRequest(this);
        }
    }
}
