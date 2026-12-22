package app.simplecloud.api.internal;

import app.simplecloud.api.internal.nats.NatsConnectionManager;
import app.simplecloud.api.internal.nats.SharedConnectionNatsClient;
import app.simplecloud.api.web.ApiClient;
import okhttp3.OkHttpClient;

/**
 * The registry owns the physical connections. Each client configures its own HTTP
 * credentials and timeouts on a client that uses the same pool and dispatcher.
 */
final class SharedResources {

    final SharedResourcesKey key;
    int clientCount;
    private final NatsConnectionManager natsConnectionManager;
    private final OkHttpClient httpClient;

    SharedResources(SharedResourcesKey key) {
        this.key = key;
        this.httpClient = new ApiClient().getHttpClient();
        this.natsConnectionManager = new NatsConnectionManager(
                key.natsUrl(),
                key.networkId(),
                key.networkSecret(),
                key.natsFailoverReconnectAfter()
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
