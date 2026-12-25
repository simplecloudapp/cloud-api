package app.simplecloud.api.internal;

import app.simplecloud.api.CloudApi;
import app.simplecloud.api.CloudApiOptions;
import app.simplecloud.api.cache.CacheConfig;
import app.simplecloud.api.cache.QueryCache;
import app.simplecloud.api.event.EventApi;
import app.simplecloud.api.group.GroupApi;
import app.simplecloud.api.internal.blueprint.BlueprintWriter;
import app.simplecloud.api.internal.event.EventApiImpl;
import app.simplecloud.api.internal.group.GroupApiImpl;
import app.simplecloud.api.internal.nats.NatsClient;
import app.simplecloud.api.internal.networkcopy.NetworkCopy;
import app.simplecloud.api.internal.persistentserver.PersistentServerApiImpl;
import app.simplecloud.api.internal.player.PlayerApiImpl;
import app.simplecloud.api.internal.server.ServerApiImpl;
import app.simplecloud.api.persistentserver.PersistentServerApi;
import app.simplecloud.api.player.PlayerApi;
import app.simplecloud.api.server.ServerApi;
import app.simplecloud.api.web.ApiClient;
import app.simplecloud.api.web.apis.BlueprintsApi;

import java.util.concurrent.Executor;

public class CloudApiImpl implements CloudApi {

    private final String networkId;
    private final ClientResources resources;
    private final QueryCache cache;
    private final ServerApi serverApi;
    private final GroupApi groupApi;
    private final PersistentServerApi persistentServerApi;
    private final EventApi eventApi;
    private final PlayerApi playerApi;

    public CloudApiImpl(CloudApiOptions options) {
        this.networkId = options.getNetworkId();
        this.resources = ClientResources.open(options);
        try {
            NatsClient natsClient = resources.getNatsClient();
            NetworkCopy networkCopy = resources.getNetworkCopy();
            Executor executor = resources.getExecutor();
            ApiClient apiClient = resources.getApiClient();
            this.cache = resources.getCache();
            this.playerApi = new PlayerApiImpl(options, natsClient, apiClient, executor);
            this.eventApi = new EventApiImpl(natsClient, networkCopy, networkId, playerApi);
            this.serverApi = new ServerApiImpl(options, cache, networkCopy, apiClient, executor);

            BlueprintWriter blueprintWriter = new BlueprintWriter(options, new BlueprintsApi(apiClient));
            this.groupApi = new GroupApiImpl(options, cache, networkCopy, apiClient, blueprintWriter, executor);
            this.persistentServerApi = new PersistentServerApiImpl(
                    options,
                    cache,
                    networkCopy,
                    apiClient,
                    blueprintWriter,
                    executor
            );

            CacheConfig config = options.getCacheConfig();
            if (config.isEnabled() && config.isAutoInvalidateOnEvents()) {
                resources.startCacheInvalidator(eventApi, config.getEventBatchWindow());
            }
        } catch (RuntimeException | Error failure) {
            resources.close();
            throw failure;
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

    /** For the platform modules. Its subscriptions end when this CloudApi closes. */
    public NatsClient getNatsClient() {
        return resources.getNatsClient();
    }

    public boolean isNatsConnected() {
        return resources.getNatsClient().isConnected();
    }

    public Executor getExecutor() {
        return resources.getExecutor();
    }

    @Override
    public String getNetworkId() {
        return networkId;
    }

    @Override
    public QueryCache cache() {
        return cache;
    }

    /**
     * Shutdown can wait up to one second for cache events, five seconds for cache revalidation
     * and one second for this instance's tasks. Only the last instance flushes and closes the
     * shared NATS connection, which can take up to three seconds.
     */
    @Override
    public void close() {
        resources.close();
    }
}
