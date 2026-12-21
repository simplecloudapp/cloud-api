package app.simplecloud.api.internal;

import app.simplecloud.api.internal.nats.NatsFailoverConnectionManager;
import app.simplecloud.api.internal.nats.NatsSession;
import app.simplecloud.api.web.ApiClient;
import okhttp3.OkHttpClient;

/**
 * The registry owns the physical connections. Each client configures its own HTTP
 * credentials and timeouts on a client that uses the same pool and dispatcher.
 */
final class SharedResources {

    final SharedResourcesKey key;
    int clientCount;
    private final NatsFailoverConnectionManager natsConnectionManager;
    private final OkHttpClient httpClient;

    SharedResources(SharedResourcesKey key) {
        this.key = key;
        this.httpClient = new ApiClient().getHttpClient();
        this.natsConnectionManager = new NatsFailoverConnectionManager(
                key.natsUrl(),
                key.networkId(),
                key.networkSecret(),
                key.natsFailoverReconnectAfter()
        );
    }

    NatsSession openNatsSession() {
        return natsConnectionManager.openSession();
    }

    OkHttpClient getHttpClient() {
        return httpClient;
    }

    void close() {
        try {
            natsConnectionManager.shutdown();
        } finally {
            httpClient.dispatcher().executorService().shutdown();
            httpClient.connectionPool().evictAll();
        }
    }
}
