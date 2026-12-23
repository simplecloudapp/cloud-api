package app.simplecloud.api.internal.cache;

import app.simplecloud.api.cache.QueryCache;

/** A cache that runs background work. Only the client that opened the cache may close it. */
public interface CloseableQueryCache extends QueryCache {
    void close();
}
