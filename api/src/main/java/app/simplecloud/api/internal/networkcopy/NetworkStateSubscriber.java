package app.simplecloud.api.internal.networkcopy;

import app.simplecloud.api.internal.nats.NatsSubscriber;
import app.simplecloud.api.internal.web.Identifiers;
import build.buf.gen.simplecloud.controller.v2.StateBatch;
import build.buf.gen.simplecloud.controller.v2.StatePulse;
import com.google.protobuf.InvalidProtocolBufferException;
import io.nats.client.Connection;
import io.nats.client.Dispatcher;
import io.nats.client.Message;
import org.jetbrains.annotations.Nullable;

import java.time.Duration;
import java.util.Locale;
import java.util.Random;
import java.util.concurrent.TimeoutException;
import java.util.logging.Logger;

public final class NetworkStateSubscriber implements NatsSubscriber {
    private static final Logger LOGGER = Logger.getLogger(NetworkStateSubscriber.class.getName());
    private static final Duration SUBSCRIPTION_FLUSH_TIMEOUT = Duration.ofSeconds(3);
    private static final Duration WARNING_INTERVAL = Duration.ofMinutes(1);

    private final String networkId;
    private final NetworkCopy networkCopy;
    private final NetworkCopySynchronizer synchronizer;
    private final Clock clock;
    private volatile @Nullable Long lastWarningAtNanos;
    private Connection connection;
    private volatile Dispatcher dispatcher;

    public NetworkStateSubscriber(String networkId, NetworkCopy networkCopy, NetworkSnapshotLoader loader) {
        this(networkId, networkCopy, loader, new SystemClock());
    }

    NetworkStateSubscriber(String networkId, NetworkCopy networkCopy, NetworkSnapshotLoader loader, Clock clock) {
        this.networkId = networkId.toLowerCase(Locale.ROOT);
        this.networkCopy = networkCopy;
        this.synchronizer = new NetworkCopySynchronizer(networkCopy, loader, clock, new Random());
        this.clock = clock;
    }

    @Override
    public void start(Connection connection) {
        if (!Identifiers.isUuid(networkId)) {
            return;
        }
        this.connection = connection;
        String subjectRoot = networkId + ".state.v1.";
        // One dispatcher preserves the order of batches and pulses.
        dispatcher = connection.createDispatcher();
        dispatcher.subscribe(subjectRoot + "batch", this::handleBatchMessage);
        dispatcher.subscribe(subjectRoot + "pulse", this::handlePulseMessage);
        networkCopy.deferReadsDuringStartup();
    }

    @Override
    public void onFirstConnection() {
        if (dispatcher == null) {
            return;
        }
        try {
            confirmSubscriptions();
            synchronizer.loadInitialState();
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        } catch (TimeoutException | RuntimeException failure) {
            LOGGER.info("Waiting for a pulse after network copy startup failed: " + failure);
        } finally {
            networkCopy.releaseWaitingReads();
        }
    }

    private void confirmSubscriptions() throws InterruptedException, TimeoutException {
        // The broker must know both subscriptions before the Controller reads the snapshot.
        connection.flush(SUBSCRIPTION_FLUSH_TIMEOUT);
    }

    @Override
    public void onConnectionChanged() {
        networkCopy.recordConnectionChange();
    }

    @Override
    public void close() {
        if (dispatcher == null) {
            return;
        }
        try {
            connection.closeDispatcher(dispatcher);
        } catch (IllegalStateException connectionAlreadyClosed) {
            // Closing the connection already removed its subscriptions.
        } finally {
            dispatcher = null;
            networkCopy.releaseWaitingReads();
        }
    }

    private void handlePulseMessage(Message message) {
        StatePulse pulse;
        try {
            pulse = StatePulse.parseFrom(message.getData());
        } catch (InvalidProtocolBufferException e) {
            warnOfUnparsableMessage("Ignored a network state pulse that could not be parsed: " + e);
            return;
        }
        synchronizer.handlePulse(pulse);
    }

    private void handleBatchMessage(Message message) {
        StateBatch batch;
        try {
            batch = StateBatch.parseFrom(message.getData());
        } catch (InvalidProtocolBufferException e) {
            warnOfUnparsableMessage("A network state batch could not be parsed: " + e);
            synchronizer.discardCopyAfterUnparsableBatch();
            return;
        }
        synchronizer.handleBatch(batch);
    }

    private void warnOfUnparsableMessage(String warning) {
        long nowNanos = clock.nanoTime();
        Long previousWarning = lastWarningAtNanos;
        boolean warnedRecently = previousWarning != null
                && nowNanos - previousWarning < WARNING_INTERVAL.toNanos();
        if (warnedRecently) {
            return;
        }
        lastWarningAtNanos = nowNanos;
        LOGGER.warning(warning);
    }
}
