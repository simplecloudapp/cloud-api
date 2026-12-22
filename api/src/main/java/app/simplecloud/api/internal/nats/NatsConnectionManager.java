package app.simplecloud.api.internal.nats;

import java.time.Duration;
import java.util.Optional;

/** Opens the NATS connection that several clients share, replaces it after a long outage, and closes it. */
public final class NatsConnectionManager {

    private final NatsExecutors executors = new NatsExecutors();
    private final SharedNatsConnection sharedConnection;
    private final NatsReconnector reconnector;

    public NatsConnectionManager(
            String natsUrl,
            String networkId,
            String networkSecret,
            Duration replaceConnectionAfter
    ) {
        this.sharedConnection = new SharedNatsConnection(natsUrl);
        NatsConnector connector = new NatsConnector(natsUrl, networkId, networkSecret, executors);
        this.reconnector = new NatsReconnector(sharedConnection, connector, replaceConnectionAfter);
        reconnector.start();
    }

    public NatsSession openSession() {
        return new NatsSession(sharedConnection);
    }

    public void shutdown() {
        reconnector.stop();
        Optional<RetiredConnection> last = sharedConnection.retire();
        try {
            last.ifPresent(RetiredConnection::flushAndClose);
        } finally {
            executors.shutdown();
        }
    }
}
