package app.simplecloud.api.internal.nats;

import app.simplecloud.api.internal.CloudApiVersion;
import app.simplecloud.api.runtime.SimpleCloudRuntime;
import io.nats.client.Connection;
import io.nats.client.Nats;
import io.nats.client.Options;

import java.io.IOException;
import java.time.Duration;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ThreadFactory;

/**
 * Opens jnats connections with SimpleCloud's settings. All their threads are daemon threads, because
 * jnats' own ones keep a server alive that stops without closing its connection.
 */
final class NatsConnector {

    private static final Duration PING_INTERVAL = Duration.ofSeconds(15);
    // Without it, a connect or reconnect over wss waits forever for a server that accepts but never answers.
    // It must be longer than two ping intervals. An idle connection reads only the answers to its pings, and
    // jnats skips a ping after it received a message.
    private static final Duration READ_TIMEOUT = Duration.ofSeconds(40);

    private final String natsUrl;
    private final String networkId;
    private final String networkSecret;
    private final ThreadFactory daemonThreadFactory = Thread.ofPlatform().daemon().name("simplecloud-nats").factory();
    private final ExecutorService executor = Executors.newCachedThreadPool(daemonThreadFactory);
    private final ScheduledExecutorService scheduledExecutor =
            Executors.newSingleThreadScheduledExecutor(daemonThreadFactory);

    NatsConnector(String natsUrl, String networkId, String networkSecret) {
        this.natsUrl = natsUrl;
        this.networkId = networkId;
        this.networkSecret = networkSecret;
    }

    Connection connect(NatsErrorListener errorListener) throws IOException, InterruptedException {
        return Nats.connect(createOptions(errorListener));
    }

    Options createOptions(NatsErrorListener errorListener) {
        return Options.builder()
                .server(natsUrl)
                .userInfo(networkId, networkSecret)
                .connectionName(createConnectionName())
                .inboxPrefix(networkId + "._INBOX")
                .maxReconnects(-1)
                .errorListener(errorListener)
                .executor(executor)
                .scheduledExecutor(scheduledExecutor)
                .connectExecutor(executor)
                .callbackExecutor(executor)
                .pingInterval(PING_INTERVAL)
                .socketReadTimeoutMillis((int) READ_TIMEOUT.toMillis())
                .build();
    }

    /** The controller reads the version from this name and saves it with the server. */
    private static String createConnectionName() {
        return "cloud-api/" + CloudApiVersion.CURRENT + "/" + SimpleCloudRuntime.serverId();
    }

    /** Stops the threads that the connections shared. jnats does not shut down executors it is given. */
    void shutdown() {
        executor.shutdownNow();
        scheduledExecutor.shutdownNow();
    }
}
