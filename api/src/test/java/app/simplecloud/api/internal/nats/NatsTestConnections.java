package app.simplecloud.api.internal.nats;

import io.nats.client.Connection;

public final class NatsTestConnections {

    private NatsTestConnections() {
    }

    public static Connection currentBrokerConnection(NatsFailoverConnectionManager manager) {
        ActiveNatsConnection activeConnection = (ActiveNatsConnection) manager.getBrokerConnection();
        return activeConnection.current();
    }
}
