package app.simplecloud.api.cache;

/**
 * Entity types that can be cached.
 * Each entity type can have different cache configuration (stale time, cache time).
 */
public enum EntityType {
    SERVER,
    GROUP,
    PERSISTENT_SERVER,
    /**
     * Player data you cache yourself under a key starting with {@code "player"} or {@code "players"}.
     * Calls to {@link app.simplecloud.api.CloudApi#player()} are never cached.
     */
    PLAYER
}
