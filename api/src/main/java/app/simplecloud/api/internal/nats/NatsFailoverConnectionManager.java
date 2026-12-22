package app.simplecloud.api.internal.nats;

import java.time.Duration;
import java.util.Optional;

public final class NatsFailoverConnectionManager {

    private final NatsThreads natsThreads;
    private final SharedNatsConnection sharedConnection;
    private final NatsReconnector reconnector;

    public NatsFailoverConnectionManager(
            String natsUrl,
            String networkId,
            String networkSecret,
            Duration failoverReconnectAfter
    ) {
        this(natsUrl, networkId, networkSecret, failoverReconnectAfter, NatsThreads.JNATS_DEFAULT);
    }

    private NatsFailoverConnectionManager(
            String natsUrl,
            String networkId,
            String networkSecret,
            Duration failoverReconnectAfter,
            NatsThreads natsThreads
    ) {
        this.natsThreads = natsThreads;
        this.sharedConnection = new SharedNatsConnection(natsUrl);
        NatsConnector connector = new NatsConnector(natsUrl, networkId, networkSecret, natsThreads);
        this.reconnector = new NatsReconnector(sharedConnection, connector, failoverReconnectAfter);
        reconnector.start();
    }

    /** For platforms that may exit without closing the connection. */
    public static NatsFailoverConnectionManager createOnDaemonThreads(
            String natsUrl,
            String networkId,
            String networkSecret,
            Duration failoverReconnectAfter
    ) {
        return new NatsFailoverConnectionManager(
                natsUrl, networkId, networkSecret, failoverReconnectAfter, new DaemonNatsThreads()
        );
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
            natsThreads.shutdown();
        }
    }
}
