package app.simplecloud.api.internal.nats;

import io.nats.client.AuthenticationException;
import io.nats.client.Connection;
import io.nats.client.Connection.Status;

import java.io.IOException;
import java.time.Duration;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Keeps one NATS connection open for all clients that share it. Only its worker thread opens and closes
 * the connection, so nobody else waits for the network.
 *
 * <p>jnats reconnects by itself after an interruption. In production, some servers never came back that
 * way. So a connection that stays down is destroyed, and a new one takes its place.
 */
public final class NatsConnectionManager {

    private static final Logger LOGGER = Logger.getLogger(NatsConnectionManager.class.getName());
    private static final Duration CHECK_INTERVAL = Duration.ofSeconds(2);
    private static final Duration PAUSE_AFTER_REJECTED_LOGIN = Duration.ofSeconds(10);
    private static final Duration FLUSH_TIMEOUT = Duration.ofSeconds(1);
    private static final Duration CLOSE_TIMEOUT = Duration.ofSeconds(3);

    private final SharedNatsConnection sharedConnection;
    private final NatsConnector connector;
    private final Duration replaceConnectionAfter;
    private final ScheduledExecutorService worker = Executors.newSingleThreadScheduledExecutor(
            Thread.ofPlatform().daemon().name("simplecloud-nats-connection").factory()
    );

    // Only the worker thread uses these.
    private long lastConnectedNanos;
    private long nextAttemptNanos = System.nanoTime();
    private boolean lastAttemptFailed;
    private boolean replacing;

    public NatsConnectionManager(
            String natsUrl,
            String networkId,
            String networkSecret,
            Duration replaceConnectionAfter
    ) {
        this.sharedConnection = new SharedNatsConnection(natsUrl);
        this.connector = new NatsConnector(natsUrl, networkId, networkSecret);
        this.replaceConnectionAfter = replaceConnectionAfter;
    }

    /** Connects in the background and keeps trying until it works. */
    public void start() {
        worker.scheduleWithFixedDelay(this::keepConnected, 0, CHECK_INTERVAL.toMillis(), TimeUnit.MILLISECONDS);
    }

    public SharedConnectionNatsClient openClient() {
        return new SharedConnectionNatsClient(sharedConnection);
    }

    /** Sends what the clients have published, then closes the connection. */
    public void close() {
        worker.execute(this::flushAndDestroyConnection);
        worker.shutdown();
        awaitWorker();
        connector.shutdown();
    }

    private void keepConnected() {
        try {
            connectOrReplaceIfNeeded();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (RuntimeException e) {
            LOGGER.log(Level.WARNING, "Failed to maintain the NATS connection", e);
        }
    }

    private void connectOrReplaceIfNeeded() throws InterruptedException {
        Connection connection = sharedConnection.getCurrentConnection();
        if (connection == null) {
            connectIfDue();
            return;
        }

        Status status = connection.getStatus();
        if (status == Status.CONNECTED) {
            lastConnectedNanos = System.nanoTime();
            return;
        }
        if (status == Status.CLOSED) {
            replaceConnection("jnats gave up on it");
            return;
        }
        if (isDownTooLong()) {
            replaceConnection("it was down for " + replaceConnectionAfter.toSeconds() + " seconds");
        }
    }

    private boolean isDownTooLong() {
        boolean replacesLostConnections = replaceConnectionAfter.isPositive();
        Duration downtime = Duration.ofNanos(System.nanoTime() - lastConnectedNanos);
        return replacesLostConnections && downtime.compareTo(replaceConnectionAfter) >= 0;
    }

    private void replaceConnection(String reason) throws InterruptedException {
        LOGGER.warning("Replacing the NATS connection because " + reason);
        replacing = true;
        destroyConnection();
        connect();
    }

    private void connectIfDue() throws InterruptedException {
        boolean due = System.nanoTime() - nextAttemptNanos >= 0;
        if (due) {
            connect();
        }
    }

    private void connect() throws InterruptedException {
        try {
            Connection connection = connector.connect();
            attach(connection);
            reportConnected();
        } catch (AuthenticationException rejectedLogin) {
            reportFailedAttempt(rejectedLogin);
            nextAttemptNanos = System.nanoTime() + PAUSE_AFTER_REJECTED_LOGIN.toNanos();
        } catch (IOException | RuntimeException failure) {
            reportFailedAttempt(failure);
        }
    }

    private void attach(Connection connection) throws InterruptedException {
        lastConnectedNanos = System.nanoTime();
        try {
            sharedConnection.attach(connection);
        } catch (RuntimeException failure) {
            destroyConnection();
            throw failure;
        }
    }

    private void reportConnected() {
        if (lastAttemptFailed || replacing) {
            LOGGER.info("Connected to NATS");
        }
        lastAttemptFailed = false;
        replacing = false;
    }

    /** Warns once per outage, because the next attempt can follow every two seconds. */
    private void reportFailedAttempt(Exception failure) {
        Level level = lastAttemptFailed ? Level.FINE : Level.WARNING;
        LOGGER.log(level, "Failed to connect to NATS, trying again until it works: " + failure.getMessage());
        lastAttemptFailed = true;
    }

    private void flushAndDestroyConnection() {
        try {
            flushConnection();
            destroyConnection();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    // jnats discards queued messages on close. A flush without a connection would only wait for a reconnect.
    private void flushConnection() throws InterruptedException {
        if (!sharedConnection.isConnected()) {
            return;
        }
        try {
            sharedConnection.requireConnection().flush(FLUSH_TIMEOUT);
        } catch (TimeoutException | RuntimeException e) {
            LOGGER.log(Level.WARNING, "Failed to flush the NATS connection before closing it; messages may be lost", e);
        }
    }

    private void destroyConnection() throws InterruptedException {
        Connection connection = sharedConnection.getCurrentConnection();
        if (connection == null) {
            return;
        }
        sharedConnection.detach();
        connection.close();
    }

    private void awaitWorker() {
        try {
            boolean finished = worker.awaitTermination(CLOSE_TIMEOUT.toMillis(), TimeUnit.MILLISECONDS);
            if (!finished) {
                LOGGER.warning("The NATS connection is still closing in the background");
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
