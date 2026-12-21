package app.simplecloud.api.internal.nats;

import io.nats.client.Connection;

public interface NatsSubscriber extends AutoCloseable {
    void start(Connection connection);

    // Runs once on a separate thread, even if the connection was already open at registration.
    void onFirstConnection();

    // Runs on the NATS or reconnect thread. Do not wait for messages here.
    void onConnectionChanged();

    @Override
    void close();
}
