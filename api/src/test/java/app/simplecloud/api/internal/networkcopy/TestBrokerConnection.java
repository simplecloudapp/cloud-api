package app.simplecloud.api.internal.networkcopy;

import app.simplecloud.api.internal.connection.BrokerConnection;

final class TestBrokerConnection implements BrokerConnection {
    volatile boolean connected = true;

    @Override
    public boolean isConnected() {
        return connected;
    }
}
