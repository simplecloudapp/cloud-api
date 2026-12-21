package app.simplecloud.api.internal.nats;

import java.time.Duration;

public final class NatsFailoverConnectionManager {

    private final NatsThreads natsThreads;
    private final SharedNatsConnection connection;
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
        this.connection = new SharedNatsConnection(natsUrl);
        NatsConnector connector = new NatsConnector(natsUrl, networkId, networkSecret, natsThreads);
        this.reconnector = new NatsReconnector(connection, connector, failoverReconnectAfter);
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
        return new NatsSession(connection);
    }

    public void shutdown() {
        reconnector.stop();
        PreviousConnection last = connection.stopAcceptingConnections();
        try {
            last.flushAndClose();
        } finally {
            natsThreads.shutdown();
        }
    }
}
