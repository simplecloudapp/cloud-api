package app.simplecloud.api.cache;

import org.jetbrains.annotations.ApiStatus;

/**
 * The kinds of data the cache stores. Each kind can have its own {@link EntityCacheConfig}.
 */
public enum EntityType {
    SERVER,
    GROUP,
    PERSISTENT_SERVER,

    /**
     * @deprecated players are not cached; will be removed in 1.0.0
     */
    @Deprecated(forRemoval = true)
    @ApiStatus.ScheduledForRemoval(inVersion = "1.0.0")
    PLAYER,

    BLUEPRINT
}
