package app.simplecloud.api.internal.nats;

import java.time.Duration;
import java.util.Optional;

/** Opens the NATS connection that several clients share, replaces it after a long outage, and closes it. */
public final class NatsConnectionManager {

    private final NatsThreads natsThreads;
    private final SharedNatsConnection sharedConnection;
    private final NatsReconnector reconnector;

    public NatsConnectionManager(
            String natsUrl,
            String networkId,
            String networkSecret,
            Duration replaceConnectionAfter
    ) {
        this(natsUrl, networkId, networkSecret, replaceConnectionAfter, NatsThreads.JNATS_DEFAULT);
    }

    private NatsConnectionManager(
            String natsUrl,
            String networkId,
            String networkSecret,
            Duration replaceConnectionAfter,
            NatsThreads natsThreads
    ) {
        this.natsThreads = natsThreads;
        this.sharedConnection = new SharedNatsConnection(natsUrl);
        NatsConnector connector = new NatsConnector(natsUrl, networkId, networkSecret, natsThreads);
        this.reconnector = new NatsReconnector(sharedConnection, connector, replaceConnectionAfter);
        reconnector.start();
    }

    /** For platforms that may exit without closing the connection. */
    public static NatsConnectionManager createOnDaemonThreads(
            String natsUrl,
            String networkId,
            String networkSecret,
            Duration replaceConnectionAfter
    ) {
        return new NatsConnectionManager(
                natsUrl, networkId, networkSecret, replaceConnectionAfter, new DaemonNatsThreads()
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
