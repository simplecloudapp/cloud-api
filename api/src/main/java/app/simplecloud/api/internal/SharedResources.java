package app.simplecloud.api.internal;

import app.simplecloud.api.CloudApiOptions;
import app.simplecloud.api.internal.nats.NatsConnectionManager;
import app.simplecloud.api.internal.nats.SharedConnectionNatsClient;
import app.simplecloud.api.internal.networkcopy.NetworkCopy;
import app.simplecloud.api.internal.networkcopy.NetworkCopySynchronizer;
import app.simplecloud.api.internal.networkcopy.SnapshotLoader;
import app.simplecloud.api.web.ApiClient;
import okhttp3.OkHttpClient;

import java.util.HashMap;
import java.util.Map;

/**
 * The physical connections and the network copy that clients with the same settings share within this class
 * loader. The first such client opens them, and the last one to release them closes them. Each client configures
 * its own HTTP credentials and timeouts on an HTTP client that uses the same pool and dispatcher.
 */
final class SharedResources {

    private static final Map<SharedResourcesKey, SharedResources> OPEN_RESOURCES = new HashMap<>();

    private final SharedResourcesKey key;
    private final NatsConnectionManager natsConnectionManager;
    private final OkHttpClient httpClient;
    private final SharedConnectionNatsClient networkCopyNatsClient;
    private final NetworkCopy networkCopy;
    private final NetworkCopySynchronizer networkCopySynchronizer;
    // Guarded by OPEN_RESOURCES.
    private int clientCount;

    private SharedResources(SharedResourcesKey key) {
        this.key = key;
        this.httpClient = new ApiClient().getHttpClient();
        this.natsConnectionManager = new NatsConnectionManager(
                key.natsUrl(),
                key.networkId(),
                key.networkSecret(),
                key.replaceNatsConnectionAfter()
        );
        this.networkCopyNatsClient = natsConnectionManager.openClient();
        this.networkCopy = new NetworkCopy(networkCopyNatsClient);
        this.networkCopySynchronizer = createNetworkCopySynchronizer();
        networkCopySynchronizer.start();
        natsConnectionManager.start();
    }

    /** Every caller must {@link #release()} them once. */
    static SharedResources acquire(CloudApiOptions options) {
        SharedResourcesKey key = SharedResourcesKey.of(options);
        synchronized (OPEN_RESOURCES) {
            SharedResources sharedResources = OPEN_RESOURCES.computeIfAbsent(key, SharedResources::new);
            sharedResources.clientCount++;
            return sharedResources;
        }
    }

    private NetworkCopySynchronizer createNetworkCopySynchronizer() {
        SnapshotLoader snapshotLoader = new SnapshotLoader(
                httpClient,
                key.controllerUrl(),
                key.networkId(),
                key.networkSecret()
        );
        return new NetworkCopySynchronizer(networkCopy, networkCopyNatsClient, snapshotLoader, key.networkId());
    }

    void release() {
        synchronized (OPEN_RESOURCES) {
            clientCount--;
            if (clientCount > 0) {
                return;
            }
            OPEN_RESOURCES.remove(key);
        }
        // A new client can open fresh connections while the old ones finish flushing.
        close();
    }

    SharedConnectionNatsClient openNatsClient() {
        return natsConnectionManager.openClient();
    }

    NetworkCopy getNetworkCopy() {
        return networkCopy;
    }

    OkHttpClient getHttpClient() {
        return httpClient;
    }

    private void close() {
        try {
            networkCopySynchronizer.close();
            networkCopyNatsClient.close();
            natsConnectionManager.close();
        } finally {
            httpClient.dispatcher().executorService().shutdown();
            httpClient.connectionPool().evictAll();
        }
    }
}
