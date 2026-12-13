package app.simplecloud.api.internal.nats;

import io.nats.client.Connection;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicInteger;

final class RecordingSubscriber implements NatsSubscriber {
    final AtomicInteger interruptionCount = new AtomicInteger();
    final CountDownLatch expectedInterruptions;
    Connection connection;

    RecordingSubscriber(int expectedCount) {
        expectedInterruptions = new CountDownLatch(expectedCount);
    }

    @Override
    public void start(Connection connection) {
        this.connection = connection;
    }

    @Override
    public void onConnectionInterrupted() {
        interruptionCount.incrementAndGet();
        expectedInterruptions.countDown();
    }
}
