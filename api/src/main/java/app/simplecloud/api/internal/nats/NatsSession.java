package app.simplecloud.api.internal.nats;

import app.simplecloud.api.event.Subscription;
import io.nats.client.Connection;
import io.nats.client.Message;
import io.nats.client.MessageHandler;

import java.time.Duration;
import java.util.LinkedHashSet;
import java.util.Set;

public final class NatsSession implements NatsClient, AutoCloseable {

    private final SharedNatsConnection sharedConnection;
    private final Set<Long> dispatcherIds = new LinkedHashSet<>();
    private volatile boolean closed;

    NatsSession(SharedNatsConnection sharedConnection) {
        this.sharedConnection = sharedConnection;
    }

    @Override
    public boolean isConnected() {
        return !closed && sharedConnection.getStatus() == Connection.Status.CONNECTED;
    }

    @Override
    public void publish(String subject, byte[] data) {
        requireOpen();
        sharedConnection.requireConnection().publish(subject, data);
    }

    @Override
    public Message request(String subject, byte[] data, Duration timeout) throws InterruptedException {
        requireOpen();
        return sharedConnection.requireConnection().request(subject, data, timeout);
    }

    @Override
    public synchronized NatsDispatcher openDispatcher() {
        requireOpen();
        long id = sharedConnection.openDispatcher();
        dispatcherIds.add(id);
        return new SessionDispatcher(this, id);
    }

    Subscription subscribe(long id, String subject, MessageHandler handler) {
        requireOpen();
        return sharedConnection.subscribe(id, subject, handler);
    }

    synchronized void closeDispatcher(long id) {
        dispatcherIds.remove(id);
        sharedConnection.closeDispatcher(id);
    }

    @Override
    public synchronized void close() {
        closed = true;
        for (long id : dispatcherIds) {
            sharedConnection.closeDispatcher(id);
        }
        dispatcherIds.clear();
    }

    private void requireOpen() {
        if (closed) {
            throw new IllegalStateException("NATS session of a closed CloudApi instance");
        }
    }
}
