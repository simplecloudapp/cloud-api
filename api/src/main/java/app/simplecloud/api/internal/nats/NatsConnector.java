package app.simplecloud.api.internal.nats;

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
    private final NatsEventLogger eventLogger = new NatsEventLogger();
    private final ThreadFactory daemonThreads = Thread.ofPlatform().daemon().name("simplecloud-nats").factory();
    private final ExecutorService executor = Executors.newCachedThreadPool(daemonThreads);
    private final ScheduledExecutorService scheduledExecutor = Executors.newSingleThreadScheduledExecutor(daemonThreads);

    NatsConnector(String natsUrl, String networkId, String networkSecret) {
        this.natsUrl = natsUrl;
        this.networkId = networkId;
        this.networkSecret = networkSecret;
    }

    Connection connect() throws IOException, InterruptedException {
        return Nats.connect(createOptions());
    }

    Options createOptions() {
        return Options.builder()
                .server(natsUrl)
                .userInfo(networkId, networkSecret)
                .inboxPrefix(networkId + "._INBOX")
                .maxReconnects(-1)
                .errorListener(eventLogger)
                .connectionListener(eventLogger)
                .executor(executor)
                .scheduledExecutor(scheduledExecutor)
                .connectExecutor(executor)
                .callbackExecutor(executor)
                .pingInterval(PING_INTERVAL)
                .socketReadTimeoutMillis((int) READ_TIMEOUT.toMillis())
                .build();
    }

    /** Stops the threads that the connections shared. jnats does not shut down executors it is given. */
    void shutdown() {
        executor.shutdownNow();
        scheduledExecutor.shutdownNow();
    }
}
