package app.simplecloud.api.internal.nats;

import io.nats.client.Connection;
import io.nats.client.Connection.Status;

import java.io.IOException;
import java.time.Duration;
import java.util.Optional;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.logging.Level;
import java.util.logging.Logger;

/** jnats retries the existing connection. A fresh connection can resolve a changed broker address. */
final class NatsReconnector {

    private static final Logger LOGGER = Logger.getLogger(NatsReconnector.class.getName());
    private static final Duration MAX_RETRY_DELAY = Duration.ofSeconds(30);

    private final SharedNatsConnection sharedConnection;
    private final NatsConnector connector;
    private final Duration failoverReconnectAfter;
    private final ScheduledExecutorService worker = Executors.newSingleThreadScheduledExecutor(
            Thread.ofPlatform().daemon().name("simplecloud-nats-failover-reconnect").factory()
    );

    private long disconnectedSince;
    private Duration retryDelay = Duration.ofSeconds(1);

    NatsReconnector(SharedNatsConnection sharedConnection, NatsConnector connector, Duration failoverReconnectAfter) {
        this.sharedConnection = sharedConnection;
        this.connector = connector;
        this.failoverReconnectAfter = failoverReconnectAfter == null ? Duration.ofSeconds(30) : failoverReconnectAfter;
    }

    void start() {
        worker.execute(this::connectIfNeeded);
    }

    void stop() {
        worker.shutdownNow();
    }

    private void connectIfNeeded() {
        if (sharedConnection.getStatus() == Status.CONNECTED) {
            resumeMonitoring();
            return;
        }

        try {
            replaceConnection();
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            return;
        } catch (Exception failure) {
            scheduleRetry(failure);
            return;
        }
        resumeMonitoring();
    }

    private void resumeMonitoring() {
        disconnectedSince = 0;
        retryDelay = Duration.ofSeconds(1);
        scheduleCheck();
    }

    private void replaceConnection() throws IOException, InterruptedException {
        Connection candidate = connector.connect();
        Optional<RetiredConnection> previous;
        try {
            previous = sharedConnection.bindAndSwitch(candidate);
        } catch (RuntimeException failure) {
            candidate.close();
            throw failure;
        }
        if (previous.isEmpty()) {
            LOGGER.fine("Initial NATS connection established");
            return;
        }
        previous.get().flushAndClose();
        LOGGER.info("Successfully established a new NATS connection after forced failover reconnect");
    }

    private void scheduleRetry(Exception failure) {
        if (worker.isShutdown()) {
            return;
        }
        LOGGER.warning("Failed to establish NATS connection, retrying in " + retryDelay + ": " + failure.getMessage());
        worker.schedule(this::connectIfNeeded, retryDelay.toSeconds(), TimeUnit.SECONDS);
        retryDelay = Duration.ofSeconds(Math.min(retryDelay.toSeconds() * 2, MAX_RETRY_DELAY.toSeconds()));
    }

    private void scheduleCheck() {
        worker.schedule(this::checkConnection, 2, TimeUnit.SECONDS);
    }

    private void checkConnection() {
        Status status;
        try {
            status = sharedConnection.getStatus();
        } catch (Exception e) {
            LOGGER.log(Level.WARNING, "Failed to monitor NATS connection state", e);
            scheduleCheck();
            return;
        }

        if (status == Status.CLOSED) {
            LOGGER.warning("Forcing full NATS reconnect: connection is CLOSED");
            connectIfNeeded();
            return;
        }
        if (status == Status.DISCONNECTED || status == Status.RECONNECTING) {
            reconnectIfDownTooLong(status);
            return;
        }
        disconnectedSince = 0;
        scheduleCheck();
    }

    private void reconnectIfDownTooLong(Status status) {
        long now = System.nanoTime();
        if (disconnectedSince == 0) {
            disconnectedSince = now;
        }
        Duration outage = Duration.ofNanos(now - disconnectedSince);
        if (failoverReconnectAfter.isPositive() && outage.compareTo(failoverReconnectAfter) >= 0) {
            LOGGER.warning("Forcing full NATS reconnect: connection stayed " + status + " for at least " + failoverReconnectAfter);
            connectIfNeeded();
            return;
        }
        scheduleCheck();
    }
}
