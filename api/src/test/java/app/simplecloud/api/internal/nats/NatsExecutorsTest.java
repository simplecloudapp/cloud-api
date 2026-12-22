package app.simplecloud.api.internal.nats;

import io.nats.client.Options;
import org.junit.jupiter.api.Test;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

class NatsExecutorsTest {

    @Test
    void aHangingConnectAttemptDoesNotBlockTheNextOne() throws Exception {
        NatsExecutors executors = new NatsExecutors();
        Options.Builder optionsBuilder = Options.builder();
        executors.applyTo(optionsBuilder);
        ExecutorService connectExecutor = optionsBuilder.build().getConnectExecutor();
        CountDownLatch neverAnswered = new CountDownLatch(1);

        try {
            connectExecutor.submit(() -> neverAnswered.await(1, TimeUnit.MINUTES));
            Future<?> nextAttempt = connectExecutor.submit(() -> {
            });

            nextAttempt.get(5, TimeUnit.SECONDS);
        } finally {
            executors.shutdown();
        }
    }
}
