package app.simplecloud.api.internal;

import app.simplecloud.api.CloudApiOptions;
import app.simplecloud.api.internal.nats.NatsFailoverConnectionManager;
import app.simplecloud.api.internal.networkcopy.NatsNetworkCopySynchronizer;
import app.simplecloud.api.internal.networkcopy.NetworkCopySynchronizer;
import app.simplecloud.api.web.ApiClient;
import io.nats.client.Connection;
import okhttp3.OkHttpClient;

import java.time.Duration;
import java.util.HashMap;
import java.util.Map;

/**
 * The NATS connection, the HTTP client and the network copy that the {@code CloudApi} instances of one class loader
 * with equal network credentials, Controller URL and NATS settings share. No instance owns them. The first instance
 * opens them, and the last one to release them closes them, so the order in which plugins stop does not matter. An
 * instance created after that opens new ones.
 */
final class SharedResources {

    private static final Map<SharingKey, SharedResources> OPEN_RESOURCES = new HashMap<>();

    private final SharingKey sharingKey;
    private final NatsFailoverConnectionManager natsConnectionManager;
    private final OkHttpClient httpClient;
    private final NatsNetworkCopySynchronizer networkCopySynchronizer;
    private int instanceCount;

    private SharedResources(SharingKey sharingKey) {
        this.sharingKey = sharingKey;
        // Built by the generated ApiClient, so it has the progress interceptor the generated code adds.
        this.httpClient = new ApiClient().getHttpClient();
        // Connects in the background, so opening under the lock does not block other instances.
        this.natsConnectionManager = new NatsFailoverConnectionManager(
                sharingKey.natsUrl(),
                sharingKey.networkId(),
                sharingKey.networkSecret(),
                sharingKey.natsFailoverReconnectAfter()
        );
        this.networkCopySynchronizer = NatsNetworkCopySynchronizer.create(
                sharingKey.networkId(),
                sharingKey.networkSecret(),
                natsConnectionManager.getConnection(),
                httpClient,
                sharingKey.controllerUrl()
        );
    }

    static SharedResources acquire(CloudApiOptions options) {
        SharingKey sharingKey = SharingKey.of(options);
        synchronized (OPEN_RESOURCES) {
            SharedResources resources = OPEN_RESOURCES.computeIfAbsent(sharingKey, SharedResources::open);
            resources.instanceCount++;
            return resources;
        }
    }

    private static SharedResources open(SharingKey sharingKey) {
        SharedResources resources = new SharedResources(sharingKey);
        resources.natsConnectionManager.addConnectionListener(
                (connection, event) -> resources.networkCopySynchronizer.handleConnectionEvent(event)
        );
        // Subscribes to the state messages and loads the first snapshot in the background.
        resources.networkCopySynchronizer.start();
        return resources;
    }

    Connection getNatsConnection() {
        return natsConnectionManager.getConnection();
    }

    OkHttpClient getHttpClient() {
        return httpClient;
    }

    NetworkCopySynchronizer getNetworkCopySynchronizer() {
        return networkCopySynchronizer;
    }

    /**
     * Call once for each {@link #acquire}. The last release closes the NATS connection and the HTTP client.
     */
    void release() {
        synchronized (OPEN_RESOURCES) {
            if (--instanceCount > 0) {
                return;
            }
            OPEN_RESOURCES.remove(sharingKey);
        }
        // Outside the lock, because the NATS close can block for about a second while it flushes.
        networkCopySynchronizer.close();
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
