package app.simplecloud.api.internal;

import app.simplecloud.api.CloudApiOptions;
import app.simplecloud.api.internal.connection.ConnectionStatus;
import app.simplecloud.api.internal.nats.NatsFailoverConnectionManager;
import app.simplecloud.api.internal.networkcopy.NetworkCopy;
import app.simplecloud.api.internal.networkcopy.NetworkCopySynchronizer;
import app.simplecloud.api.internal.networkcopy.NetworkStateSubscriber;
import app.simplecloud.api.internal.networkcopy.SnapshotLoader;
import app.simplecloud.api.web.ApiClient;
import io.nats.client.Connection;
import okhttp3.OkHttpClient;

import java.time.Duration;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

/**
 * The NATS connection, the HTTP client and the network copy that the {@code CloudApi} instances of one class
 * loader with equal NATS settings and controller URL share. No instance owns them. The first instance opens them,
 * and the last one to release them closes them, so the order in which plugins stop does not matter. An instance
 * created after that opens new ones.
 */
final class SharedResources {

    private static final Map<SharingKey, SharedResources> OPEN_RESOURCES = new HashMap<>();

    private final SharingKey sharingKey;
    private final NatsFailoverConnectionManager natsConnectionManager;
    private final OkHttpClient httpClient;
    private final NetworkCopy networkCopy;
    private final NetworkStateSubscriber networkStateSubscriber;
    private CompletableFuture<Void> initialLoad = CompletableFuture.completedFuture(null);
    private int instanceCount;

    private SharedResources(SharingKey sharingKey) {
        this.sharingKey = sharingKey;
        // Built by the generated ApiClient, so it has the progress interceptor the generated code adds.
        this.httpClient = new ApiClient().getHttpClient();
        // Reject a malformed controller URL before starting the NATS threads.
        SnapshotLoader snapshotLoader = new SnapshotLoader(
                httpClient,
                sharingKey.controllerUrl(),
                sharingKey.networkId(),
                sharingKey.networkSecret()
        );
        // Connects in the background, so opening under the lock does not block other instances.
        this.natsConnectionManager = new NatsFailoverConnectionManager(
                sharingKey.natsUrl(),
                sharingKey.networkId(),
                sharingKey.networkSecret(),
                sharingKey.natsFailoverReconnectAfter()
        );
        ConnectionStatus connectionStatus = natsConnectionManager.getConnectionStatus();
        this.networkCopy = new NetworkCopy(connectionStatus);
        NetworkCopySynchronizer synchronizer = new NetworkCopySynchronizer(networkCopy, snapshotLoader, connectionStatus);
        this.networkStateSubscriber = new NetworkStateSubscriber(sharingKey.networkId(), synchronizer);
        try {
            startNetworkSynchronization();
        } catch (RuntimeException | Error e) {
            close();
            throw e;
        }
    }

    private void startNetworkSynchronization() {
        natsConnectionManager.startSubscriber(networkStateSubscriber);
        if (!networkStateSubscriber.isSubscribed()) {
            return;
        }

        var firstConnection = natsConnectionManager.whenFirstConnected();
        initialLoad = firstConnection.toCompletableFuture()
                .thenRunAsync(networkStateSubscriber::loadInitialState, Thread::startVirtualThread);
        networkCopy.deferReadsUntil(initialLoad);
    }

    static SharedResources acquire(CloudApiOptions options) {
        SharingKey sharingKey = SharingKey.of(options);
        synchronized (OPEN_RESOURCES) {
            SharedResources resources = OPEN_RESOURCES.computeIfAbsent(sharingKey, SharedResources::new);
            resources.instanceCount++;
            return resources;
        }
    }

    Connection getNatsConnection() {
        return natsConnectionManager.getConnection();
    }

    OkHttpClient getHttpClient() {
        return httpClient;
    }

    NetworkCopy getNetworkCopy() {
        return networkCopy;
    }

    /**
     * Call once for each {@link #acquire}. The last release closes the subscriber, the NATS connection
     * and the HTTP client.
     */
    void release() {
        synchronized (OPEN_RESOURCES) {
            if (--instanceCount > 0) {
                return;
            }
            OPEN_RESOURCES.remove(sharingKey);
        }
        // Outside the lock, because the NATS close can block for about a second while it flushes.
        close();
    }

    private void close() {
        try {
            initialLoad.complete(null);
            networkStateSubscriber.close();
            natsConnectionManager.shutdown();
        } finally {
            httpClient.dispatcher().executorService().shutdown();
            httpClient.connectionPool().evictAll();
        }
    }

    private record SharingKey(
            String natsUrl,
            String networkId,
            String networkSecret,
            Duration natsFailoverReconnectAfter,
            // The network copy loads its state from this controller.
            String controllerUrl
    ) {

        static SharingKey of(CloudApiOptions options) {
            return new SharingKey(
                    options.getNatsUrl(),
                    options.getNetworkId(),
                    options.getNetworkSecret(),
                    options.getNatsFailoverReconnectAfter(),
                    options.getControllerUrl()
            );
        }
    }
}
