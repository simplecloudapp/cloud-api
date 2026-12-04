package app.simplecloud.api.cache;

/**
 * The kinds of data the cache stores. Each kind can have its own {@link EntityCacheConfig}.
 */
public enum EntityType {
    SERVER,
    GROUP,
    PERSISTENT_SERVER,
    PLAYER,
    BLUEPRINT
}
