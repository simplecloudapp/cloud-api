package app.simplecloud.api.internal.networkcopy;

import app.simplecloud.api.internal.connection.ConnectionStatus;

final class TestConnectionStatus implements ConnectionStatus {
    volatile boolean connected = true;

    @Override
    public boolean isConnected() {
        return connected;
    }
}
