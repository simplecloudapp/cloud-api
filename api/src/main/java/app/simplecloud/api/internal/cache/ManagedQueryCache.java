package app.simplecloud.api.internal.cache;

import app.simplecloud.api.cache.QueryCache;

/** Only the client that opens the cache may shut down its background work. */
public interface ManagedQueryCache extends QueryCache {
    void shutdown();
}
