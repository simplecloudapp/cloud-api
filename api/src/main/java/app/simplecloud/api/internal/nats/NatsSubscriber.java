package app.simplecloud.api.internal.nats;

import io.nats.client.Connection;

public interface NatsSubscriber {
    void start(Connection connection);

    // Runs on the NATS or reconnect thread. Do not wait for messages here.
    void onConnectionInterrupted();
}
