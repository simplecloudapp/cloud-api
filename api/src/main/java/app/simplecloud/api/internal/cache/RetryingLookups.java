package app.simplecloud.api.internal.cache;

import app.simplecloud.api.cache.QueryCache;
import app.simplecloud.api.cache.QueryKey;

import java.time.Duration;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.function.Supplier;

/**
 * Cached lookups that name one resource. The controller can briefly miss a resource that was just
 * created, so a miss is asked again before the caller sees it.
 */
public final class RetryingLookups {

    private static final Duration RETRY_DELAY = Duration.ofMillis(200);
    private static final int MAX_RETRIES = 2;

    private RetryingLookups() {
    }

    /** A {@code fetcher} result of null means the controller did not find the resource. */
    public static <T> CompletableFuture<Optional<T>> findOne(
            QueryCache cache,
            QueryKey key,
            Supplier<CompletableFuture<T>> fetcher
    ) {
        return cache.fetchWithTransientMissRecovery(key, fetcher, Objects::isNull, RETRY_DELAY, MAX_RETRIES)
                .thenApply(Optional::ofNullable);
    }

    /** An empty list means the controller did not find the resource. */
    public static <T> CompletableFuture<List<T>> listMatches(
            QueryCache cache,
            QueryKey key,
            Supplier<CompletableFuture<List<T>>> fetcher
    ) {
        return cache.fetchWithTransientMissRecovery(key, fetcher, List::isEmpty, RETRY_DELAY, MAX_RETRIES);
    }
}
