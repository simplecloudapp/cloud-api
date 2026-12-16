package app.simplecloud.api.internal;

import app.simplecloud.api.CloudApi;
import app.simplecloud.api.CloudApiOptions;
import app.simplecloud.api.cache.CacheConfig;
import app.simplecloud.api.cache.QueryCache;
import app.simplecloud.api.event.EventApi;
import app.simplecloud.api.group.GroupApi;
import app.simplecloud.api.internal.cache.CacheEventListener;
import app.simplecloud.api.internal.cache.NoOpQueryCache;
import app.simplecloud.api.internal.cache.QueryCacheImpl;
import app.simplecloud.api.internal.event.EventApiImpl;
import app.simplecloud.api.internal.group.GroupApiImpl;
import app.simplecloud.api.internal.networkstate.HttpSnapshotLoader;
import app.simplecloud.api.internal.networkstate.NetworkStateSync;
import app.simplecloud.api.internal.networkstate.OwnWrites;
import app.simplecloud.api.internal.persistentserver.PersistentServerApiImpl;
import app.simplecloud.api.internal.server.ServerApiImpl;
import app.simplecloud.api.internal.player.PlayerApiImpl;
import app.simplecloud.api.internal.web.ApiClients;
import app.simplecloud.api.web.ApiClient;
import app.simplecloud.api.persistentserver.PersistentServerApi;
import app.simplecloud.api.player.PlayerApi;
import app.simplecloud.api.server.ServerApi;
import io.nats.client.Connection;

import java.time.Duration;
import java.util.concurrent.Executor;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.logging.Level;
import java.util.logging.Logger;

public class CloudApiImpl implements CloudApi {

    private static final Logger LOGGER = Logger.getLogger(CloudApiImpl.class.getName());
    private static final Duration EXECUTOR_SHUTDOWN_TIMEOUT = Duration.ofSeconds(1);

    private final CloudApiOptions options;
    private final SharedResources sharedResources;
    private final InstanceNatsConnection natsConnection;
    private final ApiClient apiClient;
    private final QueryCache queryCache;
    private final CacheEventListener cacheEventListener;
    private final ServerApi serverApi;
    private final GroupApi groupApi;
    private final PersistentServerApi persistentServerApi;
    private final EventApi eventApi;
    private final PlayerApi playerApi;
    private final ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor();
    private final AtomicBoolean closed = new AtomicBoolean(false);

    public CloudApiImpl(CloudApiOptions options) {
        this.options = options;

        this.sharedResources = SharedResources.acquire(options);
        InstanceNatsConnection natsConnection = null;
        QueryCache queryCache = null;
        CacheEventListener cacheEventListener = null;
        try {
            natsConnection = new InstanceNatsConnection(sharedResources.getNatsConnection());
            this.natsConnection = natsConnection;

            // Initialize cache
            CacheConfig cacheConfig = options.getCacheConfig();
            if (cacheConfig.isEnabled()) {
                queryCache = new QueryCacheImpl(cacheConfig, ApiClients.maxRequestDuration(options));
            } else {
                queryCache = new NoOpQueryCache();
            }
            this.queryCache = queryCache;

            // Initialize APIs with cache
            OwnWrites ownWrites = new OwnWrites();
            this.apiClient = ApiClients.create(
                    options,
                    sharedResources.getHttpClient().newBuilder().addInterceptor(ownWrites).build()
            );
            NetworkStateSync networkState = NetworkStateSync.start(
                    natsConnection.asConnection(),
                    options.getNetworkId(),
                    new HttpSnapshotLoader(apiClient, options.getControllerUrl(), options.getNetworkId()),
                    ownWrites
            );
            this.playerApi = new PlayerApiImpl(options, natsConnection.asConnection(), apiClient, executor);
            this.eventApi = new EventApiImpl(natsConnection.asConnection(), options.getNetworkId(), playerApi);
            this.serverApi = new ServerApiImpl(options, queryCache, apiClient, executor, networkState);
            this.groupApi = new GroupApiImpl(options, queryCache, apiClient, executor, networkState);
            this.persistentServerApi = new PersistentServerApiImpl(options, queryCache, apiClient, executor, networkState);

            if (cacheConfig.isEnabled() && cacheConfig.isAutoInvalidateOnEvents()) {
                long batchWindowMs = cacheConfig.getEventBatchWindow().toMillis();
                cacheEventListener = new CacheEventListener(queryCache, eventApi, batchWindowMs);
            }
            this.cacheEventListener = cacheEventListener;
        } catch (RuntimeException | Error e) {
            // Also releases the shared resources, which would otherwise stay open after their last user closed.
            closeResources(cacheEventListener, queryCache, natsConnection);
            throw e;
        }
    }

    @Override
    public GroupApi group() {
        return groupApi;
    }

    @Override
    public ServerApi server() {
        return serverApi;
    }

    @Override
    public PersistentServerApi persistentServer() {
        return persistentServerApi;
    }

    @Override
    public EventApi event() {
        return eventApi;
    }

    @Override
    public PlayerApi player() {
        return playerApi;
    }

    /**
     * Returns this instance's NATS connection, on top of a connection it may share with other instances.
     * Closing or draining it closes only the dispatchers and subscriptions this instance created.
     * This is for internal use by integration modules.
     *
     * @return this instance's NATS connection
     */
    public Connection getNatsConnection() {
        return natsConnection.asConnection();
    }

    public Executor getExecutor() {
        return executor;
    }

    @Override
    public String getNetworkId() {
        return options.getNetworkId();
    }

    @Override
    public QueryCache cache() {
        return queryCache;
    }

    /**
     * Shutdown can wait up to one second for cache events, five seconds for cache revalidation
     * and one second for this instance's tasks. Only the last instance flushes the shared NATS
     * connection (up to one second) and closes it.
     */
    @Override
    public void close() {
        if (!closed.compareAndSet(false, true)) {
            return;
        }
        closeResources(cacheEventListener, queryCache, natsConnection);
    }

    // Takes the resources as arguments, because a failed constructor may not have assigned the fields.
    private void closeResources(
            CacheEventListener cacheEventListener,
            QueryCache queryCache,
            InstanceNatsConnection natsConnection
    ) {
        if (cacheEventListener != null) {
            try {
                cacheEventListener.shutdown();
            } catch (RuntimeException e) {
                LOGGER.log(Level.WARNING, "Failed to shutdown cache event listener", e);
            }
        }
        if (queryCache instanceof QueryCacheImpl queryCacheImpl) {
            try {
                queryCacheImpl.shutdown();
            } catch (RuntimeException e) {
                LOGGER.log(Level.WARNING, "Failed to shutdown query cache", e);
            }
        }
        // Player session reports publish on NATS from this executor,
        // so they get a short time to finish before this instance's NATS connection closes.
        executor.shutdown();
        try {
            if (!executor.awaitTermination(EXECUTOR_SHUTDOWN_TIMEOUT.toMillis(), TimeUnit.MILLISECONDS)) {
                LOGGER.warning("Tasks still running after waiting " + EXECUTOR_SHUTDOWN_TIMEOUT.toMillis()
                        + " ms at close; NATS messages they send may be lost");
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        if (natsConnection != null) {
            natsConnection.close();
        }
        releaseSharedResources();
    }

    private void releaseSharedResources() {
        try {
            sharedResources.release();
        } catch (RuntimeException e) {
            LOGGER.log(Level.WARNING, "Failed to close the connections this instance shared", e);
        }
    }
}
