package app.simplecloud.api.internal;

import app.simplecloud.api.CloudApiOptions;
import app.simplecloud.api.cache.QueryCache;
import app.simplecloud.api.event.EventApi;
import app.simplecloud.api.internal.cache.CacheEventListener;
import app.simplecloud.api.internal.cache.ManagedQueryCache;
import app.simplecloud.api.internal.cache.NoOpQueryCache;
import app.simplecloud.api.internal.cache.QueryCacheImpl;
import app.simplecloud.api.internal.nats.NatsClient;
import app.simplecloud.api.internal.nats.NatsSession;
import app.simplecloud.api.internal.web.ApiClients;
import app.simplecloud.api.web.ApiClient;

import java.time.Duration;
import java.util.concurrent.Executor;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Owns one client's tasks, cache and NATS registrations. A failed startup
 * releases the same resources in the same order as a normal close.
 */
final class ClientResources {

    private static final Logger LOGGER = Logger.getLogger(ClientResources.class.getName());

    private final SharedResources shared;
    private final AtomicBoolean closed = new AtomicBoolean();
    private final NatsSession nats;
    private final ExecutorService executor;
    private final ApiClient apiClient;
    private final ManagedQueryCache cache;
    private CacheEventListener cacheEvents;

    static ClientResources open(CloudApiOptions options) {
        SharedResources shared = SharedResourceRegistry.acquire(options);
        try {
            return new ClientResources(options, shared);
        } catch (RuntimeException | Error failure) {
            stop("shared connections", () -> SharedResourceRegistry.release(shared));
            throw failure;
        }
    }

    private ClientResources(CloudApiOptions options, SharedResources shared) {
        this.shared = shared;
        this.apiClient = ApiClients.create(options, shared.getHttpClient());
        this.cache = options.getCacheConfig().isEnabled()
                ? new QueryCacheImpl(options.getCacheConfig(), ApiClients.maxRequestDuration(options))
                : new NoOpQueryCache();
        this.nats = shared.openNatsSession();
        this.executor = Executors.newVirtualThreadPerTaskExecutor();
    }

    NatsClient nats() {
        return nats;
    }

    Executor executor() {
        return executor;
    }

    QueryCache cache() {
        return cache;
    }

    ApiClient http() {
        return apiClient;
    }

    void subscribeToCacheEvents(EventApi events, Duration batchWindow) {
        cacheEvents = new CacheEventListener(cache, batchWindow.toMillis());
        cacheEvents.subscribeTo(events);
    }

    void close() {
        boolean firstClose = closed.compareAndSet(false, true);
        if (!firstClose) {
            return;
        }
        if (cacheEvents != null) {
            stop("cache event listener", cacheEvents::shutdown);
        }
        stop("query cache", cache::shutdown);
        // Pending player session reports still need NATS to publish their messages.
        stopExecutor();
        stop("NATS session", nats::close);
        stop("shared connections", () -> SharedResourceRegistry.release(shared));
    }

    private void stopExecutor() {
        executor.shutdown();
        try {
            boolean terminated = executor.awaitTermination(1, TimeUnit.SECONDS);
            if (!terminated) {
                LOGGER.warning("Tasks still running after waiting 1000 ms at close; NATS messages they send may be lost");
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private static void stop(String name, Runnable shutdown) {
        try {
            shutdown.run();
        } catch (RuntimeException e) {
            LOGGER.log(Level.WARNING, "Failed to stop " + name, e);
        }
    }
}
