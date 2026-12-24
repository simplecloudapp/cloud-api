package app.simplecloud.api.internal;

import app.simplecloud.api.CloudApiOptions;
import app.simplecloud.api.cache.QueryCache;
import app.simplecloud.api.event.EventApi;
import app.simplecloud.api.internal.cache.CacheInvalidator;
import app.simplecloud.api.internal.cache.CloseableQueryCache;
import app.simplecloud.api.internal.cache.NoOpQueryCache;
import app.simplecloud.api.internal.cache.QueryCacheImpl;
import app.simplecloud.api.internal.nats.NatsClient;
import app.simplecloud.api.internal.nats.SharedConnectionNatsClient;
import app.simplecloud.api.internal.networkcopy.NetworkCopy;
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
 * Owns one client's tasks, cache and NATS subscriptions. A failed startup
 * releases the same resources in the same order as a normal close.
 */
final class ClientResources {

    private static final Logger LOGGER = Logger.getLogger(ClientResources.class.getName());

    private final SharedConnections sharedConnections;
    private final AtomicBoolean closed = new AtomicBoolean();
    private final SharedConnectionNatsClient natsClient;
    private final ExecutorService executor;
    private final ApiClient apiClient;
    private final CloseableQueryCache cache;
    private CacheInvalidator cacheInvalidator;

    static ClientResources open(CloudApiOptions options) {
        SharedConnections sharedConnections = SharedConnections.acquire(options);
        try {
            return new ClientResources(options, sharedConnections);
        } catch (RuntimeException | Error failure) {
            stop("shared connections", sharedConnections::release);
            throw failure;
        }
    }

    private ClientResources(CloudApiOptions options, SharedConnections sharedConnections) {
        this.sharedConnections = sharedConnections;
        this.apiClient = ApiClients.create(options, sharedConnections.getHttpClient());
        this.cache = options.getCacheConfig().isEnabled()
                ? new QueryCacheImpl(options.getCacheConfig(), ApiClients.calculateMaxRequestDuration(options))
                : new NoOpQueryCache();
        this.natsClient = sharedConnections.openNatsClient();
        this.executor = Executors.newVirtualThreadPerTaskExecutor();
    }

    NatsClient getNatsClient() {
        return natsClient;
    }

    NetworkCopy getNetworkCopy() {
        return sharedConnections.getNetworkCopy();
    }

    Executor getExecutor() {
        return executor;
    }

    QueryCache getCache() {
        return cache;
    }

    ApiClient getApiClient() {
        return apiClient;
    }

    void startCacheInvalidator(EventApi events, Duration batchWindow) {
        cacheInvalidator = new CacheInvalidator(cache, batchWindow.toMillis());
        cacheInvalidator.subscribeTo(events);
    }

    void close() {
        boolean firstClose = closed.compareAndSet(false, true);
        if (!firstClose) {
            return;
        }
        if (cacheInvalidator != null) {
            stop("cache invalidator", cacheInvalidator::shutdown);
        }
        stop("query cache", cache::close);
        // Pending player session reports still need NATS to publish their messages.
        stopExecutor();
        stop("NATS client", natsClient::close);
        stop("shared connections", sharedConnections::release);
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
