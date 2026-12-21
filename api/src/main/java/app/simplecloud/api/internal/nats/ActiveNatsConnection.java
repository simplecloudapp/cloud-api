package app.simplecloud.api.internal.nats;

import io.nats.client.Connection;
import io.nats.client.Message;
import org.jetbrains.annotations.Nullable;

final class ActiveNatsConnection implements NatsBrokerConnection {

    private volatile @Nullable Connection current;

    @Nullable Connection current() {
        return current;
    }

    void setCurrent(Connection connection) {
        current = connection;
    }

    // Subscribers can check connectivity while holding a lock that their change callback also needs.
    @Override
    public boolean isConnected() {
        Connection connection = current;
        return connection != null && connection.getStatus() == Connection.Status.CONNECTED;
    }

    @Override
    public synchronized boolean isFromCurrentConnection(Message message) {
        return message.getConnection() == current;
    }
}
