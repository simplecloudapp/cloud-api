package app.simplecloud.api.internal.integration.heap;

import app.simplecloud.api.CloudApiOptions;
import app.simplecloud.api.internal.nats.NatsConnectionManager;
import app.simplecloud.api.runtime.SimpleCloudRuntime;
import org.jetbrains.annotations.Nullable;

/**
 * Reports heap usage on platforms that otherwise need no CloudApi.
 */
public final class StandaloneHeapUsageReporter {

    private @Nullable NatsConnectionManager natsConnectionManager;
    private @Nullable HeapUsageReporter heapUsageReporter;

    public void start() {
        String serverId = SimpleCloudRuntime.findServerId().orElse(null);
        if (serverId == null) {
            return;
        }
        CloudApiOptions options = CloudApiOptions.DEFAULT;
        natsConnectionManager = NatsConnectionManager.createOnDaemonThreads(
                options.getNatsUrl(),
                options.getNetworkId(),
                options.getNetworkSecret(),
                options.getNatsFailoverReconnectAfter());
        heapUsageReporter =
                new HeapUsageReporter(natsConnectionManager.getConnection(), options.getNetworkId(), serverId);
        heapUsageReporter.start();
    }

    public void stop() {
        if (heapUsageReporter == null) {
            return;
        }
        heapUsageReporter.stop();
        if (natsConnectionManager != null) {
            natsConnectionManager.shutdown();
        }
    }
}
