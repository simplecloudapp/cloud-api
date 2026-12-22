package app.simplecloud.api.internal;

import app.simplecloud.api.internal.nats.NatsConnectionManager;
import app.simplecloud.api.internal.nats.SharedConnectionNatsClient;
import app.simplecloud.api.web.ApiClient;
import okhttp3.OkHttpClient;

/**
 * Owns the physical connections that several clients use. {@link SharedConnectionsRegistry} counts those
 * clients. Each one configures its own HTTP credentials and timeouts on an HTTP client that uses the same
 * pool and dispatcher.
 */
final class SharedConnections {

    final SharedConnectionsKey key;
    int clientCount;
    private final NatsConnectionManager natsConnectionManager;
    private final OkHttpClient httpClient;

    SharedConnections(SharedConnectionsKey key) {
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

    SharedConnectionNatsClient openNatsClient() {
        return natsConnectionManager.openClient();
    }

    OkHttpClient getHttpClient() {
        return httpClient;
    }

    void close() {
        try {
            natsConnectionManager.close();
        } finally {
            httpClient.dispatcher().executorService().shutdown();
            httpClient.connectionPool().evictAll();
        }
    }
}
