package app.simplecloud.api.cache;

import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;

import java.time.Duration;

/**
 * Cache settings for one {@link EntityType}, overriding the defaults of {@link CacheConfig}.
 *
 * @param staleTime the stale time for this entity type, or null to use the default
 * @param cacheTime the cache time for this entity type, or null to use the default
 * @param enabled whether caching is enabled for this entity type
 */
public record EntityCacheConfig(
        @Nullable Duration staleTime, @Nullable Duration cacheTime, boolean enabled) {

    /**
     * @deprecated use {@link #staleTime()}; will be removed in 1.0.0
     */
    @Deprecated(forRemoval = true)
    @ApiStatus.ScheduledForRemoval(inVersion = "1.0.0")
    public @Nullable Duration getStaleTime() {
        return staleTime;
    }

    /**
     * @deprecated use {@link #cacheTime()}; will be removed in 1.0.0
     */
    @Deprecated(forRemoval = true)
    @ApiStatus.ScheduledForRemoval(inVersion = "1.0.0")
    public @Nullable Duration getCacheTime() {
        return cacheTime;
    }

    /**
     * @deprecated use {@link #enabled()}; will be removed in 1.0.0
     */
    @Deprecated(forRemoval = true)
    @ApiStatus.ScheduledForRemoval(inVersion = "1.0.0")
    public boolean isEnabled() {
        return enabled;
    }

    /**
     * Creates a builder for a new config. Caching is enabled by default.
     *
     * @return a new builder
     */
    public static Builder builder() {
        return new Builder();
    }

    /**
     * Builds an {@link EntityCacheConfig}.
     */
    public static class Builder {
        private @Nullable Duration staleTime;
        private @Nullable Duration cacheTime;
        private boolean enabled = true;

        /**
         * Sets the stale time for this entity type.
         * Data older than this is considered stale and will trigger background refresh.
         *
         * @param staleTime the stale time
         * @return this builder
         */
        public Builder staleTime(@Nullable Duration staleTime) {
            this.staleTime = staleTime;
            return this;
        }

        /**
         * Sets the cache time for this entity type.
         * Data older than this will be evicted from cache.
         *
         * @param cacheTime the cache time
         * @return this builder
         */
        public Builder cacheTime(@Nullable Duration cacheTime) {
            this.cacheTime = cacheTime;
            return this;
        }

        /**
         * Sets whether caching is enabled for this entity type.
         *
         * @param enabled true to enable caching, false to disable
         * @return this builder
         */
        public Builder enabled(boolean enabled) {
            this.enabled = enabled;
            return this;
        }

        /**
         * Builds the config.
         *
         * @return the config
         */
        public EntityCacheConfig build() {
            return new EntityCacheConfig(staleTime, cacheTime, enabled);
        }
    }
}
