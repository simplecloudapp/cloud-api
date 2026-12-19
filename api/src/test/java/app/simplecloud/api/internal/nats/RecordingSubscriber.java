package app.simplecloud.api.internal.nats;

import io.nats.client.Connection;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicInteger;

final class RecordingSubscriber implements NatsSubscriber {
    final CountDownLatch firstConnection = new CountDownLatch(1);
    boolean closed;
    final AtomicInteger connectionChangeCount = new AtomicInteger();
    final CountDownLatch expectedChanges;
    Connection connection;

    RecordingSubscriber(int expectedCount) {
        expectedChanges = new CountDownLatch(expectedCount);
    }

    @Override
    public void start(Connection connection) {
        this.connection = connection;
    }

    @Override
    public void onFirstConnection() {
        firstConnection.countDown();
    }

    @Override
    public void close() {
        closed = true;
    }

    @Override
    public void onConnectionChanged() {
        connectionChangeCount.incrementAndGet();
        expectedChanges.countDown();
    }
}
