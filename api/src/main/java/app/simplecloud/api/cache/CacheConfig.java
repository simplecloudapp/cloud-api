package app.simplecloud.api.cache;

import java.time.Duration;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import org.jetbrains.annotations.ApiStatus;

/**
 * Configuration for the query cache.
 */
public final class CacheConfig {

    /**
     * A config with the cache turned off. Every read goes to the controller.
     */
    public static final CacheConfig DISABLED = builder().enabled(false).build();

    /**
     * The default config. Entries get stale after 5 seconds, servers after 3 and groups, persistent servers and
     * blueprints after 10. They are dropped after 2 minutes, and at most 500 are kept.
     */
    public static final CacheConfig DEFAULT = builder().build();

    private final boolean enabled;
    private final Duration defaultStaleTime;
    private final Duration defaultCacheTime;
    private final Map<EntityType, EntityCacheConfig> entityConfigs;
    private final boolean autoInvalidateOnEvents;
    private final int maxEntries;
    private final Duration eventBatchWindow;

    private CacheConfig(Builder builder) {
        this.enabled = builder.enabled;
        this.defaultStaleTime = builder.defaultStaleTime;
        this.defaultCacheTime = builder.defaultCacheTime;
        this.entityConfigs = Collections.unmodifiableMap(new HashMap<>(builder.entityConfigs));
        this.autoInvalidateOnEvents = builder.autoInvalidateOnEvents;
        this.maxEntries = builder.maxEntries;
        this.eventBatchWindow = builder.eventBatchWindow;
    }

    /**
     * Returns whether caching is enabled.
     */
    public boolean isEnabled() {
        return enabled;
    }

    /**
     * Returns the default stale time for all entity types.
     */
    public Duration getDefaultStaleTime() {
        return defaultStaleTime;
    }

    /**
     * Returns the default cache time for all entity types.
     */
    public Duration getDefaultCacheTime() {
        return defaultCacheTime;
    }

    /**
     * Returns the entity-specific cache configurations.
     */
    public Map<EntityType, EntityCacheConfig> getEntityConfigs() {
        return entityConfigs;
    }

    /**
     * Returns whether entries are invalidated when an event says the data changed.
     */
    public boolean isAutoInvalidateOnEvents() {
        return autoInvalidateOnEvents;
    }

    /**
     * Returns the maximum number of entries in the cache.
     */
    public int getMaxEntries() {
        return maxEntries;
    }

    /**
     * Returns the configured batching window for event-based cache invalidation.
     *
     * @deprecated Has no effect. Cache entries are invalidated as soon as an event arrives.
     */
    @Deprecated(forRemoval = true)
    @ApiStatus.ScheduledForRemoval(inVersion = "1.0.0")
    public Duration getEventBatchWindow() {
        return eventBatchWindow;
    }

    /**
     * Returns the batching window for event-based cache invalidation.
     *
     * @deprecated Has no effect. Cache entries are invalidated as soon as an event arrives.
     */
    @Deprecated(forRemoval = true)
    @ApiStatus.ScheduledForRemoval(inVersion = "1.0.0")
    public Duration getEventDebounceTime() {
        return getEventBatchWindow();
    }

    /**
     * Creates a builder that starts with the values of {@link #DEFAULT}.
     *
     * @return a new builder
     */
    public static Builder builder() {
        return new Builder();
    }

    /**
     * Builds a {@link CacheConfig}.
     */
    public static class Builder {
        private boolean enabled = true;
        private Duration defaultStaleTime = Duration.ofSeconds(5);
        private Duration defaultCacheTime = Duration.ofMinutes(2);
        private Map<EntityType, EntityCacheConfig> entityConfigs = createDefaultEntityConfigs();
        private boolean autoInvalidateOnEvents = true;
        private int maxEntries = 500;
        private Duration eventBatchWindow = Duration.ofMillis(50);

        private static Map<EntityType, EntityCacheConfig> createDefaultEntityConfigs() {
            Map<EntityType, EntityCacheConfig> configs = new HashMap<>();
            configs.put(EntityType.SERVER, staleAfter(Duration.ofSeconds(3)));
            configs.put(EntityType.GROUP, staleAfter(Duration.ofSeconds(10)));
            configs.put(EntityType.PERSISTENT_SERVER, staleAfter(Duration.ofSeconds(10)));
            configs.put(EntityType.PLAYER, staleAfter(Duration.ofSeconds(5)));
            configs.put(EntityType.BLUEPRINT, staleAfter(Duration.ofSeconds(10)));
            return configs;
        }

        private static EntityCacheConfig staleAfter(Duration staleTime) {
            return EntityCacheConfig.builder().staleTime(staleTime).build();
        }

        /**
         * Sets whether caching is enabled globally.
         *
         * @param enabled true to enable caching, false to disable
         * @return this builder
         */
        public Builder enabled(boolean enabled) {
            this.enabled = enabled;
            return this;
        }

        /**
         * Sets the default stale time. Data older than this is considered stale
         * and will trigger a background refresh while still returning cached data.
         *
         * @param staleTime the stale time (default: 5 seconds)
         * @return this builder
         */
        public Builder defaultStaleTime(Duration staleTime) {
            this.defaultStaleTime = staleTime;
            return this;
        }

        /**
         * Sets the default cache time. Data older than this will be evicted from cache.
         *
         * @param cacheTime the cache time (default: 2 minutes)
         * @return this builder
         */
        public Builder defaultCacheTime(Duration cacheTime) {
            this.defaultCacheTime = cacheTime;
            return this;
        }

        /**
         * Adds entity-specific cache configuration.
         *
         * @param entityType the entity type
         * @param config the configuration for this entity type
         * @return this builder
         */
        public Builder entityConfig(EntityType entityType, EntityCacheConfig config) {
            this.entityConfigs.put(entityType, config);
            return this;
        }

        /**
         * Sets whether to automatically invalidate cache entries when NATS events arrive.
         * For example, when a ServerUpdatedEvent is received, the cached server data
         * is automatically invalidated.
         *
         * @param autoInvalidate true to enable auto-invalidation (default: true)
         * @return this builder
         */
        public Builder autoInvalidateOnEvents(boolean autoInvalidate) {
            this.autoInvalidateOnEvents = autoInvalidate;
            return this;
        }

        /**
         * Sets the maximum number of entries in the cache.
         * When exceeded, least recently used entries are evicted.
         *
         * @param maxEntries the maximum number of entries (default: 500)
         * @return this builder
         */
        public Builder maxEntries(int maxEntries) {
            this.maxEntries = maxEntries;
            return this;
        }

        /**
         * Sets the batching window for event-based cache invalidation.
         *
         * @param batchWindow the window length
         * @return this builder
         * @deprecated Has no effect. Cache entries are invalidated as soon as an event arrives.
         */
        @Deprecated(forRemoval = true)
        @ApiStatus.ScheduledForRemoval(inVersion = "1.0.0")
        public Builder eventBatchWindow(Duration batchWindow) {
            this.eventBatchWindow = batchWindow;
            return this;
        }

        /**
         * Sets the batching window for event-based cache invalidation.
         *
         * @param debounceTime the window length (default: 50ms)
         * @return this builder
         * @deprecated Has no effect. Cache entries are invalidated as soon as an event arrives.
         */
        @Deprecated(forRemoval = true)
        @ApiStatus.ScheduledForRemoval(inVersion = "1.0.0")
        public Builder eventDebounceTime(Duration debounceTime) {
            return eventBatchWindow(debounceTime);
        }

        /**
         * Builds the config.
         *
         * @return the config
         */
        public CacheConfig build() {
            return new CacheConfig(this);
        }
    }
}
