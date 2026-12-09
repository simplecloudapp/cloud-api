package app.simplecloud.api.cache;

import org.jetbrains.annotations.Nullable;

import java.time.Duration;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.concurrent.TimeUnit;
import java.util.function.Predicate;
import java.util.function.Supplier;

/**
 * Caches the answers of the controller's REST API.
 */
public interface QueryCache {

    /**
     * Returns the data for a key from the cache, or fetches it.
     *
     * <ol>
     *   <li>Fresh data is returned right away.</li>
     *   <li>Stale data is returned right away and fetched again in the background.</li>
     *   <li>Without data, the fetcher runs and its result is cached.</li>
     * </ol>
     *
     * <p>Calls with the same key at the same time share one request.
     *
     * @param key the query key
     * @param fetcher the function to fetch fresh data from the network
     * @param <T> the data type
     * @return a CompletableFuture with the data (from cache or network)
     */
    <T> CompletableFuture<T> fetch(QueryKey key, Supplier<CompletableFuture<T>> fetcher);

    /**
     * Like {@link #fetch(QueryKey, Supplier)}, but fetches again while the result looks like a miss.
     *
     * <p>Useful for lookups right after a create, where the controller can answer "not found" for a short
     * moment. If the last retry is still a miss, it is not kept in the cache.
     *
     * @param key the query key
     * @param fetcher the function to fetch fresh data from the source
     * @param isTransientMiss returns true when the result should be fetched again
     * @param retryDelay delay between retries
     * @param maxRetries maximum number of retries after the initial fetch
     * @param <T> the data type
     * @return a CompletableFuture with the resolved data
     */
    default <T> CompletableFuture<T> fetchWithTransientMissRecovery(
            QueryKey key,
            Supplier<CompletableFuture<T>> fetcher,
            Predicate<T> isTransientMiss,
            Duration retryDelay,
            int maxRetries) {
        Objects.requireNonNull(key, "key");
        Objects.requireNonNull(fetcher, "fetcher");
        Objects.requireNonNull(isTransientMiss, "isTransientMiss");
        Objects.requireNonNull(retryDelay, "retryDelay");

        if (maxRetries < 0) {
            throw new IllegalArgumentException("maxRetries must be >= 0");
        }
        if (retryDelay.isNegative()) {
            throw new IllegalArgumentException("retryDelay must be >= 0");
        }

        return fetch(key, fetcher)
                .thenCompose(
                        result -> recoverTransientMiss(key, fetcher, isTransientMiss, retryDelay, maxRetries, result));
    }

    /**
     * Returns the cached entry for a key.
     *
     * @param key the query key
     * @param <T> the data type
     * @return the cache entry, or null if not in cache
     */
    <T> @Nullable CacheEntry<T> get(QueryKey key);

    /**
     * Puts data into the cache.
     *
     * @param key the query key
     * @param data the data to cache
     * @param <T> the data type
     */
    <T> void set(QueryKey key, T data);

    /**
     * Removes one entry.
     *
     * @param key the exact key to invalidate
     */
    void invalidate(QueryKey key);

    /**
     * Removes all entries whose key starts with the parts of the pattern.
     * For example, {@code invalidateAll(QueryKey.of("servers"))} invalidates:
     * <ul>
     *   <li>{@code QueryKey.of("servers")}</li>
     *   <li>{@code QueryKey.of("servers", "group", "Lobby")}</li>
     *   <li>{@code QueryKey.of("servers", "query", ...)}</li>
     * </ul>
     *
     * @param keyPattern the pattern to match
     */
    void invalidateAll(QueryKey keyPattern);

    /**
     * Removes all entries of a type.
     *
     * @param type the entity type to invalidate
     */
    void invalidateByType(EntityType type);

    /**
     * Clears all cache entries.
     */
    void clear();

    /**
     * Returns the hit and miss counts of the cache.
     *
     * @return the cache statistics
     */
    CacheStats getStats();

    /**
     * Returns the keys of all cached entries.
     *
     * @return the set of cached keys
     */
    Set<QueryKey> getKeys();

    private <T> CompletableFuture<T> recoverTransientMiss(
            QueryKey key,
            Supplier<CompletableFuture<T>> fetcher,
            Predicate<T> isTransientMiss,
            Duration retryDelay,
            int retriesRemaining,
            T result) {
        if (!isTransientMiss.test(result)) {
            return CompletableFuture.completedFuture(result);
        }

        if (retriesRemaining == 0) {
            dropCachedMiss(key, isTransientMiss);
            return CompletableFuture.completedFuture(result);
        }

        Executor afterRetryDelay = CompletableFuture.delayedExecutor(retryDelay.toMillis(), TimeUnit.MILLISECONDS);
        return CompletableFuture.runAsync(() -> {}, afterRetryDelay)
                .thenCompose(ignored -> dropMissAndFetch(key, fetcher, isTransientMiss))
                .thenCompose(retriedResult -> recoverTransientMiss(
                        key, fetcher, isTransientMiss, retryDelay, retriesRemaining - 1, retriedResult));
    }

    private <T> CompletableFuture<T> dropMissAndFetch(
            QueryKey key, Supplier<CompletableFuture<T>> fetcher, Predicate<T> isTransientMiss) {
        dropCachedMiss(key, isTransientMiss);
        return fetch(key, fetcher);
    }

    private <T> void dropCachedMiss(QueryKey key, Predicate<T> isTransientMiss) {
        CacheEntry<T> entry = get(key);
        if (entry != null && isTransientMiss.test(entry.getData())) {
            invalidate(key);
        }
    }
}
