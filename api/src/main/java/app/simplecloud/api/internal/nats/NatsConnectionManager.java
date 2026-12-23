package app.simplecloud.api.internal.nats;

import io.nats.client.AuthenticationException;
import io.nats.client.Connection;
import io.nats.client.Connection.Status;

import java.io.IOException;
import java.time.Duration;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.TimeoutException;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Keeps one NATS connection open for all clients that share it. Its thread opens a connection, shares it
 * until it is lost, closes it and starts again.
 *
 * <p>jnats reconnects by itself after a short interruption and then sends what was published meanwhile.
 * A connection that stays down is replaced. What was published on it is never sent, so no message arrives
 * minutes late. The replacement also recovers when jnats gives up after two rejected logins.
 */
public final class NatsConnectionManager {

    private static final Logger LOGGER = Logger.getLogger(NatsConnectionManager.class.getName());
    private static final Duration CHECK_INTERVAL = Duration.ofSeconds(2);
    private static final Duration PAUSE_AFTER_FAILED_ATTEMPT = Duration.ofSeconds(2);
    private static final Duration PAUSE_AFTER_REJECTED_LOGIN = Duration.ofSeconds(10);
    private static final Duration FLUSH_TIMEOUT = Duration.ofSeconds(1);
    private static final Duration CLOSE_TIMEOUT = Duration.ofSeconds(3);

    private final String natsUrl;
    private final NatsConnectionHolder connectionHolder;
    private final NatsConnector connector;
    private final Duration replaceConnectionAfter;
    private final Thread connectionThread = Thread.ofPlatform()
            .daemon()
            .name("simplecloud-nats-connection")
            .unstarted(this::keepConnected);

    // The reasons of the current outage. Only the connection thread uses them.
    private final Set<String> reportedReasons = new HashSet<>();

    // Written under this object's lock, so that a waiting connection thread notices it.
    private volatile boolean closeRequested;

    public NatsConnectionManager(
            String natsUrl,
            String networkId,
            String networkSecret,
            Duration replaceConnectionAfter
    ) {
        this.natsUrl = natsUrl;
        this.connectionHolder = new NatsConnectionHolder(natsUrl);
        this.connector = new NatsConnector(natsUrl, networkId, networkSecret);
        this.replaceConnectionAfter = replaceConnectionAfter;
    }

    /** Connects in the background and keeps trying until it works. */
    public void start() {
        connectionThread.start();
    }

    public SharedConnectionNatsClient openClient() {
        return new SharedConnectionNatsClient(connectionHolder);
    }

    /** Sends what the clients have published, then closes the connection. */
    public void close() {
        requestClose();
        try {
            connectionThread.join(CLOSE_TIMEOUT);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private void keepConnected() {
        try {
            while (!closeRequested) {
                connectAndShareOrPause();
            }
        } catch (InterruptedException e) {
            LOGGER.log(Level.SEVERE, "The NATS connection thread was interrupted; NATS stays down", e);
        } finally {
            connector.shutdown();
        }
    }

    /**
     * On a full heap, even the handling of a failed attempt can fail. This thread must survive that, because
     * nothing else opens a connection again. It logs nothing here because logging can be what failed.
     */
    private void connectAndShareOrPause() throws InterruptedException {
        try {
            connectAndShare();
        } catch (RuntimeException | Error ignored) {
            awaitCloseRequest(PAUSE_AFTER_FAILED_ATTEMPT);
        }
    }

    private void connectAndShare() throws InterruptedException {
        NatsErrorListener errorListener = new NatsErrorListener();
        try {
            Connection connection = connector.connect(errorListener);
            shareUntilLost(connection);
        } catch (AuthenticationException rejectedLogin) {
            reportOutage(rejectedLogin.getMessage());
            awaitCloseRequest(PAUSE_AFTER_REJECTED_LOGIN);
        } catch (IOException failedAttempt) {
            // jnats tells the reason only to the error listener, on another thread and sometimes late.
            awaitCloseRequest(PAUSE_AFTER_FAILED_ATTEMPT);
            reportOutage(errorListener.getLastFailureReason());
        } catch (RuntimeException | Error failure) {
            reportOutage(failure.toString());
            awaitCloseRequest(PAUSE_AFTER_FAILED_ATTEMPT);
        }
    }

    private void shareUntilLost(Connection connection) throws InterruptedException {
        try {
            connectionHolder.attach(connection);
            reportConnected();
            awaitLoss(connection);
        } finally {
            detachAndClose(connection);
        }
    }

    private void detachAndClose(Connection connection) throws InterruptedException {
        try {
            connectionHolder.detach();
            flushIfConnected(connection);
        } finally {
            connection.close();
        }
    }

    /**
     * Returns when the connection is down for too long, when jnats gave up on it, or on a close request.
     * It creates no objects while the connection works, so a full heap does not make this thread give it up.
     */
    private void awaitLoss(Connection connection) throws InterruptedException {
        long lastConnectedNanos = System.nanoTime();
        while (!closeRequested) {
            Status status = connection.getStatus();
            if (status == Status.CLOSED) {
                reportOutage("the server rejected the login twice");
                return;
            }
            if (status == Status.CONNECTED) {
                lastConnectedNanos = System.nanoTime();
            } else {
                Duration downtime = Duration.ofNanos(System.nanoTime() - lastConnectedNanos);
                if (isTooLong(downtime)) {
                    reportOutage("the connection was down for " + downtime.toSeconds() + " seconds");
                    return;
                }
            }
            awaitCloseRequest(CHECK_INTERVAL);
        }
    }

    private boolean isTooLong(Duration downtime) {
        boolean replacesLostConnections = replaceConnectionAfter.isPositive();
        return replacesLostConnections && downtime.compareTo(replaceConnectionAfter) >= 0;
    }

    // jnats discards queued messages on close. A flush without a connection would only wait for a reconnect.
    private void flushIfConnected(Connection connection) throws InterruptedException {
        if (connection.getStatus() != Status.CONNECTED) {
            return;
        }
        try {
            connection.flush(FLUSH_TIMEOUT);
        } catch (TimeoutException | RuntimeException e) {
            LOGGER.warning("Failed to flush the NATS connection before closing it; messages may be lost: " + e);
        }
    }

    private synchronized void requestClose() {
        closeRequested = true;
        notifyAll();
    }

    // Not a CountDownLatch: on a full heap, its await() ignores the timeout.
    private synchronized void awaitCloseRequest(Duration timeout) throws InterruptedException {
        if (!closeRequested) {
            wait(timeout.toMillis());
        }
    }

    /** Warns once per reason, because the next attempt follows after a few seconds. */
    private void reportOutage(String reason) {
        boolean isNewReason = reportedReasons.add(reason);
        if (isNewReason) {
            LOGGER.warning("No connection to NATS at " + natsUrl + ", trying again until it works: " + reason);
        }
    }

    private void reportConnected() {
        if (!reportedReasons.isEmpty()) {
            LOGGER.info("Connected to NATS");
            reportedReasons.clear();
        }
    }
}
