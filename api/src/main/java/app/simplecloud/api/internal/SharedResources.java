package app.simplecloud.api.internal;

import app.simplecloud.api.CloudApiOptions;
import app.simplecloud.api.internal.connection.BrokerConnection;
import app.simplecloud.api.internal.nats.NatsFailoverConnectionManager;
import app.simplecloud.api.internal.networkcopy.NetworkCopy;
import app.simplecloud.api.internal.networkcopy.NetworkSnapshotLoader;
import app.simplecloud.api.internal.networkcopy.NetworkStateSubscriber;
import app.simplecloud.api.web.ApiClient;
import io.nats.client.Connection;
import okhttp3.OkHttpClient;

import java.time.Duration;
import java.util.HashMap;
import java.util.Map;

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
    private int instanceCount;

    private SharedResources(SharingKey sharingKey) {
        this.sharingKey = sharingKey;
        this.httpClient = createHttpClient();
        // Validate the controller URL before starting any NATS threads.
        NetworkSnapshotLoader snapshotLoader = createSnapshotLoader();
        this.natsConnectionManager = connectToNats();
        try {
            BrokerConnection brokerConnection = natsConnectionManager.getBrokerConnection();
            this.networkCopy = new NetworkCopy(brokerConnection);
            startNetworkSynchronization(snapshotLoader);
        } catch (RuntimeException | Error failure) {
            close();
            throw failure;
        }
    }

    private static OkHttpClient createHttpClient() {
        // Built by the generated ApiClient, so it has the progress interceptor the generated code adds.
        return new ApiClient().getHttpClient();
    }

    private NetworkSnapshotLoader createSnapshotLoader() {
        return new NetworkSnapshotLoader(
                httpClient,
                sharingKey.controllerUrl(),
                sharingKey.networkId(),
                sharingKey.networkSecret()
        );
    }

    private NatsFailoverConnectionManager connectToNats() {
        // Connects in the background, so opening under the lock does not block other instances.
        return new NatsFailoverConnectionManager(
                sharingKey.natsUrl(),
                sharingKey.networkId(),
                sharingKey.networkSecret(),
                sharingKey.natsFailoverReconnectAfter()
        );
    }

    private void startNetworkSynchronization(NetworkSnapshotLoader snapshotLoader) {
        NetworkStateSubscriber subscriber = new NetworkStateSubscriber(
                sharingKey.networkId(), networkCopy, snapshotLoader
        );
        natsConnectionManager.startSubscriber(subscriber);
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
