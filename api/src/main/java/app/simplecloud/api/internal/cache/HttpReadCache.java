package app.simplecloud.api.internal.cache;

import app.simplecloud.api.cache.EntityType;
import app.simplecloud.api.cache.QueryCache;
import app.simplecloud.api.cache.QueryKey;

import java.time.Duration;
import java.util.concurrent.CompletableFuture;
import java.util.function.Predicate;
import java.util.function.Supplier;

public final class HttpReadCache {
    private final QueryCache cache;
    private final EntityType entityType;
    private volatile boolean outdated;

    public HttpReadCache(QueryCache cache, EntityType entityType) {
        this.cache = cache;
        this.entityType = entityType;
    }

    public void markOutdated() {
        outdated = true;
    }

    public <T> CompletableFuture<T> fetch(QueryKey key, Supplier<CompletableFuture<T>> fetcher) {
        clearIfOutdated();
        return cache.fetch(key, fetcher);
    }

    public <T> CompletableFuture<T> fetchWithTransientMissRecovery(
            QueryKey key,
            Supplier<CompletableFuture<T>> fetcher,
            Predicate<T> isTransientMiss,
            Duration retryDelay,
            int maxRetries
    ) {
        clearIfOutdated();
        return cache.fetchWithTransientMissRecovery(key, fetcher, isTransientMiss, retryDelay, maxRetries);
    }

    private void clearIfOutdated() {
        if (outdated) {
            // Clear first so concurrent HTTP reads cannot reuse results from before the copy took over.
            cache.invalidateByType(entityType);
            outdated = false;
        }
    }
}
