package app.simplecloud.api.internal.nats;

import io.nats.client.Connection;
import io.nats.client.Message;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

public final class NatsSession implements NatsClient, AutoCloseable {

    private final SharedNatsConnection connection;
    private final List<SessionDispatcher> dispatchers = new ArrayList<>();
    private volatile boolean closed;

    NatsSession(SharedNatsConnection connection) {
        this.connection = connection;
    }

    @Override
    public boolean isConnected() {
        return !closed && connection.status() == Connection.Status.CONNECTED;
    }

    @Override
    public void publish(String subject, byte[] data) {
        requireOpen();
        connection.current().publish(subject, data);
    }

    @Override
    public Message request(String subject, byte[] data, Duration timeout) throws InterruptedException {
        requireOpen();
        return connection.current().request(subject, data, timeout);
    }

    @Override
    public synchronized NatsDispatcher openDispatcher() {
        requireOpen();
        SessionDispatcher dispatcher = new SessionDispatcher(connection);
        dispatchers.add(dispatcher);
        return dispatcher;
    }

    @Override
    public synchronized void close() {
        closed = true;
        for (SessionDispatcher dispatcher : dispatchers) {
            dispatcher.close();
        }
        dispatchers.clear();
    }

    private void requireOpen() {
        if (closed) {
            throw new IllegalStateException("NATS session of a closed CloudApi instance");
        }
    }
}
