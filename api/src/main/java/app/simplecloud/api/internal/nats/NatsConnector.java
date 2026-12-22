package app.simplecloud.api.internal.nats;

import io.nats.client.Connection;
import io.nats.client.Nats;
import io.nats.client.Options;

import java.io.IOException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ThreadFactory;

/**
 * Opens jnats connections with SimpleCloud's settings. All their threads are daemon threads, because
 * jnats' own ones keep a server alive that stops without closing its connection.
 */
final class NatsConnector {

    // Without it, a connect or reconnect over wss waits forever for a server that accepts but never answers.
    // It must be longer than jnats' ping interval of two minutes, because an idle connection reads nothing else.
    private static final int READ_TIMEOUT_MILLIS = 150_000;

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
                .socketReadTimeoutMillis(READ_TIMEOUT_MILLIS)
                .build();
    }

    /** Stops the threads that the connections shared. jnats does not shut down executors it is given. */
    void shutdown() {
        executor.shutdownNow();
        scheduledExecutor.shutdownNow();
    }
}
