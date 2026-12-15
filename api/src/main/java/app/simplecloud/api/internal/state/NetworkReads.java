package app.simplecloud.api.internal.state;

import app.simplecloud.api.cache.QueryCache;
import app.simplecloud.api.cache.QueryKey;
import app.simplecloud.api.internal.cache.NoOpQueryCache;
import org.jetbrains.annotations.Nullable;

import java.time.Duration;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.Supplier;
import java.util.logging.Level;
import java.util.logging.Logger;

public record NetworkReads(QueryCache cache, @Nullable NetworkStateClient state) {
    private static final Logger LOGGER = Logger.getLogger(NetworkReads.class.getName());
    private static final QueryCache UNCACHED = new NoOpQueryCache();

    public NetworkReads(QueryCache cache) {
        this(cache, null);
    }

    public <T> CompletableFuture<Optional<T>> find(QueryKey key, Function<NetworkView, T> local,
                                                   Supplier<CompletableFuture<T>> http) {
        return fetch(key, local, http, Objects::isNull).thenApply(Optional::ofNullable);
    }

    public <T> CompletableFuture<List<T>> list(QueryKey key, Function<NetworkView, List<T>> local,
                                               Supplier<CompletableFuture<List<T>>> http, boolean exact) {
        return fetch(key, local, http, exact ? List::isEmpty : null);
    }

    private <T> CompletableFuture<T> fetch(QueryKey key, Function<NetworkView, T> local,
                                            Supplier<CompletableFuture<T>> http, @Nullable Predicate<T> miss) {
        // While synchronizing, neither a local answer nor a fallback should pass through the
        // stale-while-revalidate cache. Exact lookups still retry transient misses on either path.
        boolean enabled = state != null && state.enabled();
        QueryCache queries = enabled ? UNCACHED : cache;
        Supplier<CompletableFuture<T>> source = enabled ? () -> read(key, local, http) : http;
        if (miss == null) return queries.fetch(key, source);
        return queries.fetchWithTransientMissRecovery(key, source, miss, Duration.ofMillis(200), 2);
    }

    private <T> CompletableFuture<T> read(QueryKey key, Function<NetworkView, T> local,
                                          Supplier<CompletableFuture<T>> http) {
        NetworkView view = state.current(key.getEntityType());
        if (view != null) {
            try {
                return CompletableFuture.completedFuture(local.apply(view));
            } catch (RuntimeException e) {
                // Leave validation errors and wire values this SDK cannot represent to the HTTP API.
                LOGGER.log(Level.FINE, "Cannot answer query from network state", e);
            }
        }
        return http.get();
    }
}
