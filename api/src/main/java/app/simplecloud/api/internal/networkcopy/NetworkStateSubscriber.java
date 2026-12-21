package app.simplecloud.api.internal.networkcopy;

import app.simplecloud.api.internal.nats.NatsBrokerConnection;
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
import java.util.concurrent.TimeoutException;
import java.util.logging.Logger;

public final class NetworkStateSubscriber implements NatsSubscriber {
    private static final Logger LOGGER = Logger.getLogger(NetworkStateSubscriber.class.getName());
    private static final Duration SUBSCRIPTION_FLUSH_TIMEOUT = Duration.ofSeconds(3);
    private static final Duration WARNING_INTERVAL = Duration.ofMinutes(1);

    private final String networkId;
    private final NatsBrokerConnection brokerConnection;
    private final NetworkCopyLifecycle copyLifecycle;
    private final NetworkCopySynchronizer synchronizer;
    private final Clock clock;
    private @Nullable Long lastWarningAtNanos;
    private Connection connection;
    private volatile Dispatcher dispatcher;

    public NetworkStateSubscriber(
            String networkId,
            NatsBrokerConnection brokerConnection,
            NetworkCopyLifecycle copyLifecycle,
            NetworkCopySynchronizer synchronizer
    ) {
        this(networkId, brokerConnection, copyLifecycle, synchronizer, new SystemClock());
    }

    NetworkStateSubscriber(
            String networkId,
            NatsBrokerConnection brokerConnection,
            NetworkCopyLifecycle copyLifecycle,
            NetworkCopySynchronizer synchronizer,
            Clock clock
    ) {
        this.networkId = networkId.toLowerCase(Locale.ROOT);
        this.brokerConnection = brokerConnection;
        this.copyLifecycle = copyLifecycle;
        this.synchronizer = synchronizer;
        this.clock = clock;
    }

    @Override
    public void start(Connection connection) {
        if (!Identifiers.isUuid(networkId)) {
            copyLifecycle.finishInitialization();
            return;
        }
        this.connection = connection;
        subscribeToNetworkState();
    }

    private void subscribeToNetworkState() {
        String subjectRoot = networkId + ".state.v1.";
        // One dispatcher preserves the order of batches and pulses.
        dispatcher = connection.createDispatcher();
        dispatcher.subscribe(subjectRoot + "batch", this::handleBatchMessage);
        dispatcher.subscribe(subjectRoot + "pulse", this::handlePulseMessage);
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
            copyLifecycle.finishInitialization();
        }
    }

    private void confirmSubscriptions() throws InterruptedException, TimeoutException {
        // The broker must know both subscriptions before the Controller reads the snapshot.
        connection.flush(SUBSCRIPTION_FLUSH_TIMEOUT);
    }

    @Override
    public void onConnectionChanged() {
        copyLifecycle.recordConnectionChange();
    }

    @Override
    public void close() {
        try {
            if (dispatcher != null) {
                connection.closeDispatcher(dispatcher);
            }
        } catch (IllegalStateException connectionAlreadyClosed) {
            // Closing the connection already removed its subscriptions.
        } finally {
            dispatcher = null;
            copyLifecycle.finishInitialization();
        }
    }

    // Old and new dispatchers can overlap. Finish an admitted message before checking the next one.
    private synchronized void handlePulseMessage(Message message) {
        if (!brokerConnection.isFromCurrentConnection(message)) {
            return;
        }
        try {
            StatePulse pulse = StatePulse.parseFrom(message.getData());
            synchronizer.handlePulse(pulse);
        } catch (InvalidProtocolBufferException e) {
            warnOfMalformedMessage("Ignored a network state pulse that could not be parsed: " + e);
        }
    }

    private synchronized void handleBatchMessage(Message message) {
        if (!brokerConnection.isFromCurrentConnection(message)) {
            return;
        }
        try {
            StateBatch batch = StateBatch.parseFrom(message.getData());
            synchronizer.handleBatch(batch);
        } catch (InvalidProtocolBufferException e) {
            warnOfMalformedMessage("A network state batch could not be parsed: " + e);
            synchronizer.handleMalformedBatch();
        }
    }

    private void warnOfMalformedMessage(String warning) {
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
