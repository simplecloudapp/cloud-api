package app.simplecloud.api.blueprint;

import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Creates a blueprint. Fields left null get the dashboard defaults, such as Java 21.
 *
 * <p>{@link BlueprintApi#createBlueprint(CreateBlueprintRequest)} requires a name. Inline blueprints of groups and
 * persistent servers use the name of the group or persistent server when no name is set.
 */
public class CreateBlueprintRequest {
    private @Nullable String name;
    private @Nullable String configurator;
    private @Nullable String minecraftVersion;
    private @Nullable RuntimeConfig runtimeConfig;
    private @Nullable String serverSoftware;
    private @Nullable String serverUrl;
    private @Nullable String softwareVersion;
    private @Nullable List<String> workflowSteps;

    /**
     * @deprecated use {@link #builder()}; will be removed in 1.0.0
     */
    @Deprecated(forRemoval = true)
    @ApiStatus.ScheduledForRemoval(inVersion = "1.0.0")
    public CreateBlueprintRequest() {}

    /**
     * Creates a builder for a new request.
     *
     * @return a new builder
     */
    public static Builder builder() {
        return new Builder();
    }

    /**
     * Returns the name of the blueprint, or null if not set.
     *
     * @return the name of the blueprint, or null if not set
     */
    public @Nullable String getName() {
        return name;
    }

    /**
     * @deprecated use {@link #builder()}; will be removed in 1.0.0
     */
    @Deprecated(forRemoval = true)
    @ApiStatus.ScheduledForRemoval(inVersion = "1.0.0")
    public CreateBlueprintRequest setName(@Nullable String name) {
        this.name = name;
        return this;
    }

    /**
     * Returns the configurator that sets up the server files, or null if not set.
     *
     * @return the configurator that sets up the server files, or null if not set
     */
    public @Nullable String getConfigurator() {
        return configurator;
    }

    /**
     * @deprecated use {@link #builder()}; will be removed in 1.0.0
     */
    @Deprecated(forRemoval = true)
    @ApiStatus.ScheduledForRemoval(inVersion = "1.0.0")
    public CreateBlueprintRequest setConfigurator(@Nullable String configurator) {
        this.configurator = configurator;
        return this;
    }

    /**
     * Returns the Minecraft version, such as {@code 1.21.4}, or null if not set.
     *
     * @return the Minecraft version, such as {@code 1.21.4}, or null if not set
     */
    public @Nullable String getMinecraftVersion() {
        return minecraftVersion;
    }

    /**
     * @deprecated use {@link #builder()}; will be removed in 1.0.0
     */
    @Deprecated(forRemoval = true)
    @ApiStatus.ScheduledForRemoval(inVersion = "1.0.0")
    public CreateBlueprintRequest setMinecraftVersion(@Nullable String minecraftVersion) {
        this.minecraftVersion = minecraftVersion;
        return this;
    }

    /**
     * Returns how the server process is run, or null if not set.
     *
     * @return how the server process is run, or null if not set
     */
    public @Nullable RuntimeConfig getRuntimeConfig() {
        return runtimeConfig;
    }

    /**
     * @deprecated use {@link #builder()}; will be removed in 1.0.0
     */
    @Deprecated(forRemoval = true)
    @ApiStatus.ScheduledForRemoval(inVersion = "1.0.0")
    public CreateBlueprintRequest setRuntimeConfig(@Nullable RuntimeConfig runtimeConfig) {
        this.runtimeConfig = runtimeConfig;
        return this;
    }

    /**
     * Returns the server software, such as {@code paper}, or null if not set.
     *
     * @return the server software, such as {@code paper}, or null if not set
     */
    public @Nullable String getServerSoftware() {
        return serverSoftware;
    }

    /**
     * @deprecated use {@link #builder()}; will be removed in 1.0.0
     */
    @Deprecated(forRemoval = true)
    @ApiStatus.ScheduledForRemoval(inVersion = "1.0.0")
    public CreateBlueprintRequest setServerSoftware(@Nullable String serverSoftware) {
        this.serverSoftware = serverSoftware;
        return this;
    }

    /**
     * Returns the download URL of the server software, or null if not set.
     *
     * @return the download URL of the server software, or null if not set
     */
    public @Nullable String getServerUrl() {
        return serverUrl;
    }

    /**
     * @deprecated use {@link #builder()}; will be removed in 1.0.0
     */
    @Deprecated(forRemoval = true)
    @ApiStatus.ScheduledForRemoval(inVersion = "1.0.0")
    public CreateBlueprintRequest setServerUrl(@Nullable String serverUrl) {
        this.serverUrl = serverUrl;
        return this;
    }

    /**
     * Returns the version of the server software, or null if not set.
     *
     * @return the version of the server software, or null if not set
     */
    public @Nullable String getSoftwareVersion() {
        return softwareVersion;
    }

    /**
     * @deprecated use {@link #builder()}; will be removed in 1.0.0
     */
    @Deprecated(forRemoval = true)
    @ApiStatus.ScheduledForRemoval(inVersion = "1.0.0")
    public CreateBlueprintRequest setSoftwareVersion(@Nullable String softwareVersion) {
        this.softwareVersion = softwareVersion;
        return this;
    }

    /**
     * Returns the workflow steps that prepare the server files, or null if not set.
     *
     * @return the workflow steps that prepare the server files, or null if not set
     */
    public @Nullable List<String> getWorkflowSteps() {
        return workflowSteps;
    }

    /**
     * @deprecated use {@link #builder()}; will be removed in 1.0.0
     */
    @Deprecated(forRemoval = true)
    @ApiStatus.ScheduledForRemoval(inVersion = "1.0.0")
    public CreateBlueprintRequest setWorkflowSteps(@Nullable List<String> workflowSteps) {
        this.workflowSteps = workflowSteps;
        return this;
    }

    /**
     * Builds a {@link CreateBlueprintRequest}.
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
         * Sets how the server process is run.
         *
         * @param runtimeConfig how the server process is run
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
         * Sets the workflow steps that prepare the server files.
         *
         * @param workflowSteps the workflow steps that prepare the server files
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
        public CreateBlueprintRequest build() {
            return new CreateBlueprintRequest()
                    .setName(name)
                    .setConfigurator(configurator)
                    .setMinecraftVersion(minecraftVersion)
                    .setRuntimeConfig(runtimeConfig)
                    .setServerSoftware(serverSoftware)
                    .setServerUrl(serverUrl)
                    .setSoftwareVersion(softwareVersion)
                    .setWorkflowSteps(workflowSteps);
        }
    }
}
