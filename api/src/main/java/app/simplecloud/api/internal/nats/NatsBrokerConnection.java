package app.simplecloud.api.internal.nats;

import app.simplecloud.api.internal.connection.BrokerConnection;
import io.nats.client.Message;

public interface NatsBrokerConnection extends BrokerConnection {
    boolean isFromCurrentConnection(Message message);
}
