package app.simplecloud.api.internal;

import app.simplecloud.api.CloudApiOptions;
import app.simplecloud.api.internal.nats.NatsConnectionManager;
import app.simplecloud.api.internal.nats.SharedConnectionNatsClient;
import app.simplecloud.api.web.ApiClient;
import okhttp3.OkHttpClient;

import java.util.HashMap;
import java.util.Map;

/**
 * The physical connections that clients with the same settings share within this class loader. The first such
 * client opens them, and the last one to release them closes them. Each client configures its own HTTP
 * credentials and timeouts on an HTTP client that uses the same pool and dispatcher.
 */
final class SharedConnections {

    private static final Map<SharedConnectionsKey, SharedConnections> OPEN_CONNECTIONS = new HashMap<>();

    private final SharedConnectionsKey key;
    private final NatsConnectionManager natsConnectionManager;
    private final OkHttpClient httpClient;
    // Guarded by OPEN_CONNECTIONS.
    private int clientCount;

    private SharedConnections(SharedConnectionsKey key) {
        this.key = key;
        this.httpClient = new ApiClient().getHttpClient();
        this.natsConnectionManager = new NatsConnectionManager(
                key.natsUrl(),
                key.networkId(),
                key.networkSecret(),
                key.replaceNatsConnectionAfter()
        );
        natsConnectionManager.start();
    }

    /** Every caller must {@link #release()} them once. */
    static SharedConnections acquire(CloudApiOptions options) {
        SharedConnectionsKey key = SharedConnectionsKey.of(options);
        synchronized (OPEN_CONNECTIONS) {
            SharedConnections sharedConnections = OPEN_CONNECTIONS.computeIfAbsent(key, SharedConnections::new);
            sharedConnections.clientCount++;
            return sharedConnections;
        }
    }

    void release() {
        synchronized (OPEN_CONNECTIONS) {
            clientCount--;
            if (clientCount > 0) {
                return;
            }
            OPEN_CONNECTIONS.remove(key);
        }
        // A new client can open fresh connections while the old ones finish flushing.
        close();
    }

    SharedConnectionNatsClient openNatsClient() {
        return natsConnectionManager.openClient();
    }

    OkHttpClient getHttpClient() {
        return httpClient;
    }

    private void close() {
        try {
            natsConnectionManager.close();
        } finally {
            httpClient.dispatcher().executorService().shutdown();
            httpClient.connectionPool().evictAll();
        }
    }
}
