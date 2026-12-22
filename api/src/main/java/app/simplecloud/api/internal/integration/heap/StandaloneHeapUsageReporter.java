package app.simplecloud.api.internal.integration.heap;

import app.simplecloud.api.CloudApiOptions;
import app.simplecloud.api.internal.nats.NatsConnectionManager;
import app.simplecloud.api.internal.nats.SharedConnectionNatsClient;
import app.simplecloud.api.runtime.SimpleCloudRuntime;

/**
 * Reports heap usage on platforms that otherwise need no CloudApi. It opens only a NATS connection,
 * and none outside SimpleCloud, where there is no server to report for. All its threads are daemon
 * threads, so it cannot keep a server from exiting, also on a platform that never calls {@link #stop()}.
 */
public final class StandaloneHeapUsageReporter {

    private NatsConnectionManager natsConnectionManager;
    private SharedConnectionNatsClient natsClient;
    private HeapUsageReporter heapUsageReporter;

    public void start() {
        String serverId = SimpleCloudRuntime.serverId();
        if (serverId.isBlank()) {
            return;
        }
        CloudApiOptions options = CloudApiOptions.DEFAULT;
        natsConnectionManager = new NatsConnectionManager(
                options.getNatsUrl(),
                options.getNetworkId(),
                options.getNetworkSecret(),
                options.getNatsFailoverReconnectAfter()
        );
        natsConnectionManager.start();
        natsClient = natsConnectionManager.openClient();
        heapUsageReporter = new HeapUsageReporter(natsClient, options.getNetworkId(), serverId);
        heapUsageReporter.start();
    }

    public void stop() {
        if (heapUsageReporter == null) {
            return;
        }
        heapUsageReporter.stop();
        natsClient.close();
        natsConnectionManager.close();
    }
}
