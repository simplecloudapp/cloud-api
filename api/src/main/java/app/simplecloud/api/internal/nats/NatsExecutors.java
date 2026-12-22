package app.simplecloud.api.internal.nats;

import io.nats.client.Options;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;

/**
 * The threads jnats runs on. They are daemon threads, because the default ones keep a server alive that
 * stops without closing its connection. A replacement connection uses the same executors as the old one.
 */
final class NatsExecutors {

    private static final int JNATS_DEFAULT_SCHEDULER_THREADS = 3;

    private final ExecutorService executor = Executors.newCachedThreadPool(NatsExecutors::newDaemonThread);
    private final ScheduledExecutorService scheduledExecutor =
            Executors.newScheduledThreadPool(JNATS_DEFAULT_SCHEDULER_THREADS, NatsExecutors::newDaemonThread);
    private final ExecutorService callbackExecutor =
            Executors.newSingleThreadExecutor(NatsExecutors::newDaemonThread);

    void applyTo(Options.Builder optionsBuilder) {
        optionsBuilder.executor(executor);
        // Not a single thread: the old connection may still be retrying while its replacement connects.
        optionsBuilder.connectExecutor(executor);
        optionsBuilder.scheduledExecutor(scheduledExecutor);
        optionsBuilder.callbackExecutor(callbackExecutor);
    }

    /** jnats does not shut down executors it is given. */
    void shutdown() {
        executor.shutdownNow();
        scheduledExecutor.shutdownNow();
        callbackExecutor.shutdownNow();
    }

    private static Thread newDaemonThread(Runnable task) {
        Thread thread = new Thread(task, "simplecloud-nats");
        thread.setDaemon(true);
        return thread;
    }
}
