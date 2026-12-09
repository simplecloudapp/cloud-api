package app.simplecloud.api.group;

import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;

/**
 * Where the files of new servers come from.
 *
 * @param type whether {@code blueprint} or {@code image} is used
 * @param blueprint the id of the blueprint, used with {@link SourceType#BLUEPRINT}
 * @param image the container image, used with {@link SourceType#IMAGE}
 */
public record SourceConfig(
        @Nullable SourceType type,
        @Nullable String blueprint,
        @Nullable String image) {

    /**
     * @deprecated use {@link #type()}; will be removed in 1.0.0
     */
    @Deprecated(forRemoval = true)
    @ApiStatus.ScheduledForRemoval(inVersion = "1.0.0")
    public @Nullable SourceType getType() {
        return type;
    }

    /**
     * @deprecated use {@link #blueprint()}; will be removed in 1.0.0
     */
    @Deprecated(forRemoval = true)
    @ApiStatus.ScheduledForRemoval(inVersion = "1.0.0")
    public @Nullable String getBlueprint() {
        return blueprint;
    }

    /**
     * @deprecated use {@link #image()}; will be removed in 1.0.0
     */
    @Deprecated(forRemoval = true)
    @ApiStatus.ScheduledForRemoval(inVersion = "1.0.0")
    public @Nullable String getImage() {
        return image;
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
     * Builds a {@link SourceConfig}.
     */
    public static class Builder {
        private @Nullable SourceType type;
        private @Nullable String blueprint;
        private @Nullable String image;

        /**
         * Sets the source type.
         *
         * @param type the source type
         * @return this builder
         */
        public Builder type(@Nullable SourceType type) {
            this.type = type;
            return this;
        }

        /**
         * Sets the id of the blueprint.
         *
         * @param blueprint the id of the blueprint
         * @return this builder
         */
        public Builder blueprint(@Nullable String blueprint) {
            this.blueprint = blueprint;
            return this;
        }

        /**
         * Sets the container image.
         *
         * @param image the container image
         * @return this builder
         */
        public Builder image(@Nullable String image) {
            this.image = image;
            return this;
        }

        /**
         * Builds the config.
         *
         * @return the config
         */
        public SourceConfig build() {
            return new SourceConfig(type, blueprint, image);
        }
    }
}
