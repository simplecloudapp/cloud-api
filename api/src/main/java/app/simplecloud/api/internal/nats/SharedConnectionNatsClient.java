package app.simplecloud.api.internal.nats;

import io.nats.client.Message;
import org.jetbrains.annotations.Nullable;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeoutException;

/** One client on the shared connection. Closing it ends only its own subscriptions. */
public final class SharedConnectionNatsClient implements NatsClient, AutoCloseable {

    private static final Duration SUBSCRIBE_TIMEOUT = Duration.ofSeconds(3);

    private final NatsConnectionHolder connectionHolder;
    private final List<NatsDispatcher> dispatchers = new ArrayList<>();
    private volatile boolean closed;

    SharedConnectionNatsClient(NatsConnectionHolder connectionHolder) {
        this.connectionHolder = connectionHolder;
    }

    @Override
    public boolean isConnected() {
        return !closed && connectionHolder.isConnected();
    }

    @Override
    public @Nullable NatsSession findSession() {
        return closed ? null : connectionHolder.findSession();
    }

    @Override
    public void awaitSubscriptions() throws InterruptedException, TimeoutException {
        connectionHolder.awaitConnection().flush(SUBSCRIBE_TIMEOUT);
    }

    @Override
    public void publish(String subject, byte[] data) {
        requireOpen();
        connectionHolder.requireConnection().publish(subject, data);
    }

    @Override
    public @Nullable Message request(String subject, byte[] data, Duration timeout) throws InterruptedException {
        requireOpen();
        return connectionHolder.requireConnection().request(subject, data, timeout);
    }

    @Override
    public synchronized NatsDispatcher openDispatcher() {
        requireOpen();
        NatsDispatcher dispatcher = connectionHolder.openDispatcher();
        dispatchers.add(dispatcher);
        return dispatcher;
    }

    @Override
    public synchronized void close() {
        closed = true;
        for (NatsDispatcher dispatcher : dispatchers) {
            dispatcher.close();
        }
        dispatchers.clear();
    }

    private void requireOpen() {
        if (closed) {
            throw new IllegalStateException("NATS client of a closed CloudApi instance");
        }
    }
}
