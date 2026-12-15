package app.simplecloud.api.internal.networkstate;

import build.buf.gen.simplecloud.controller.v2.NetworkState;
import build.buf.gen.simplecloud.controller.v2.StateBatch;
import build.buf.gen.simplecloud.controller.v2.StateCopyMode;
import build.buf.gen.simplecloud.controller.v2.StatePulse;
import com.google.protobuf.InvalidProtocolBufferException;
import io.nats.client.Connection;
import io.nats.client.Dispatcher;
import io.nats.client.Message;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.time.Duration;
import java.time.Instant;
import java.time.InstantSource;
import java.util.Optional;
import java.util.concurrent.ThreadLocalRandom;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Keeps this client's copy of the network state in step with the controller, in the mode the
 * controller's pulses name.
 *
 * <p>The copy starts from {@code GET /v0/network-state} and follows the batches on
 * {@code <network>.state.v1.batch}. The pulse on {@code <network>.state.v1.pulse} names the mode and the
 * newest revision and, in modes {@code sync} and {@code answer}, a checksum. Whenever the copy may be
 * wrong, it is dropped and loaded again. Every message and every load runs on one NATS dispatcher
 * thread, so a load holds back the messages that arrive meanwhile, and they apply after it.
 *
 * <p>The copy answers reads only in mode {@code answer}, within 15 seconds of the last pulse, and once
 * it shows this client's own writes.
 */
public final class NetworkStateSync implements NetworkStateReads {

    private static final Logger LOGGER = Logger.getLogger(NetworkStateSync.class.getName());

    private static final Duration PULSE_TIMEOUT = Duration.ofSeconds(15);
    private static final Duration CHECKSUM_RELOAD_SPACING = Duration.ofMinutes(10);
    private static final Duration FAILED_LOAD_RETRY_DELAY = Duration.ofSeconds(30);
    private static final Duration REFRESH_AFTER_MIN = Duration.ofMinutes(25);
    private static final Duration REFRESH_AFTER_SPREAD = Duration.ofMinutes(10);

    private final String networkId;
    private final SnapshotLoader snapshotLoader;
    private final OwnWrites ownWrites;
    private final InstantSource clock;

    // Written on the dispatcher thread, read by any thread.
    private volatile StateCopyMode mode = StateCopyMode.STATE_COPY_MODE_OFF;
    private volatile @Nullable Instant lastPulseAt;
    private volatile @Nullable StateCopy copy;

    // Used on the dispatcher thread only.
    private LoadReason nextLoadReason = LoadReason.START;
    private Instant loadNotBefore = Instant.MIN;
    private Instant refreshAt = Instant.MAX;
    private @Nullable Instant lastChecksumLoadAt;

    NetworkStateSync(String networkId, SnapshotLoader snapshotLoader, OwnWrites ownWrites, InstantSource clock) {
        this.networkId = networkId;
        this.snapshotLoader = snapshotLoader;
        this.ownWrites = ownWrites;
        this.clock = clock;
    }

    /**
     * Starts following the network state on {@code connection}. Closing the connection's dispatcher ends it.
     */
    public static NetworkStateSync start(
            Connection connection,
            String networkId,
            SnapshotLoader snapshotLoader,
            OwnWrites ownWrites
    ) {
        NetworkStateSync sync = new NetworkStateSync(networkId, snapshotLoader, ownWrites, InstantSource.system());
        // One dispatcher delivers both subjects on one thread, in the order the controller sent them.
        Dispatcher dispatcher = connection.createDispatcher(null);
        dispatcher.subscribe(networkId + ".state.v1.batch", sync::handleMessage);
        dispatcher.subscribe(networkId + ".state.v1.pulse", sync::handleMessage);
        return sync;
    }

    @Override
    public Optional<StateCopyReader> findReader() {
        StateCopy current = copy;
        Instant pulseAt = lastPulseAt;
        if (mode != StateCopyMode.STATE_COPY_MODE_ANSWER || current == null || pulseAt == null) {
            return Optional.empty();
        }
        if (clock.instant().isAfter(pulseAt.plus(PULSE_TIMEOUT)) || !ownWrites.areShownBy(current)) {
            return Optional.empty();
        }
        return Optional.of(new StateCopyReader(current, networkId));
    }

    void handleMessage(Message message) {
        try {
            if (message.getSubject().endsWith(".batch")) {
                handleBatch(StateBatch.parseFrom(message.getData()));
            } else {
                handlePulse(StatePulse.parseFrom(message.getData()));
            }
        } catch (InvalidProtocolBufferException e) {
            LOGGER.log(Level.WARNING, "Unreadable network state message on " + message.getSubject(), e);
            dropCopy(LoadReason.UNREADABLE);
            loadIfMissing();
        }
    }

    void handleBatch(StateBatch batch) {
        StateCopy current = copy;
        if (current == null) {
            return;
        }
        if (batch.getHistoryId() != current.historyId()) {
            dropCopy(LoadReason.HISTORY);
        } else if (Long.compareUnsigned(batch.getRevision(), current.revision()) <= 0) {
            return;
        } else if (Long.compareUnsigned(batch.getBaseRevision(), current.revision()) > 0) {
            dropCopy(LoadReason.GAP);
        } else {
            copy = current.applyBatch(batch);
            return;
        }
        loadIfMissing();
    }

    void handlePulse(StatePulse pulse) {
        lastPulseAt = clock.instant();
        mode = pulse.getCopyMode() == StateCopyMode.STATE_COPY_MODE_SYNC
                || pulse.getCopyMode() == StateCopyMode.STATE_COPY_MODE_ANSWER
                ? pulse.getCopyMode()
                : StateCopyMode.STATE_COPY_MODE_OFF;
        if (mode == StateCopyMode.STATE_COPY_MODE_OFF) {
            copy = null;
            nextLoadReason = LoadReason.START;
            return;
        }

        StateCopy current = copy;
        if (current != null) {
            LoadReason fault = findReloadReason(current, pulse);
            if (fault == null) {
                copy = current.withMetrics(pulse.getMetricsList());
            } else {
                dropCopy(fault);
            }
        }
        loadIfMissing();
    }

    private @Nullable LoadReason findReloadReason(StateCopy current, StatePulse pulse) {
        if (pulse.getHistoryId() != current.historyId()) {
            return LoadReason.HISTORY;
        }
        // Batches arrive before the pulse that names their revision, so a higher one means a lost batch.
        int revisionOrder = Long.compareUnsigned(pulse.getRevision(), current.revision());
        if (revisionOrder > 0) {
            return LoadReason.GAP;
        }
        if (revisionOrder == 0 && pulse.hasChecksum() && pulse.getChecksum() != current.computeChecksum()) {
            return LoadReason.CHECKSUM;
        }
        if (ownWrites.hasUnreportedWriteAfterLoadOf(current)) {
            return LoadReason.NO_REVISION;
        }
        if (!clock.instant().isBefore(refreshAt)) {
            return LoadReason.REFRESH;
        }
        return null;
    }

    private void dropCopy(LoadReason reason) {
        copy = null;
        nextLoadReason = reason;
        // A second wrong copy within the spacing keeps this client on HTTP until the spacing has passed.
        if (reason == LoadReason.CHECKSUM && lastChecksumLoadAt != null) {
            Instant spacingEnd = lastChecksumLoadAt.plus(CHECKSUM_RELOAD_SPACING);
            if (spacingEnd.isAfter(loadNotBefore)) {
                loadNotBefore = spacingEnd;
            }
        }
    }

    private void loadIfMissing() {
        Instant now = clock.instant();
        if (copy != null || mode == StateCopyMode.STATE_COPY_MODE_OFF || now.isBefore(loadNotBefore)) {
            return;
        }
        LoadReason reason = nextLoadReason;
        long writesBeforeLoad = ownWrites.countWrites();
        NetworkState snapshot;
        try {
            snapshot = snapshotLoader.loadSnapshot(reason);
        } catch (IOException | RuntimeException e) {
            LOGGER.log(Level.WARNING, "Loading the network state failed; reads use HTTP and the load is retried in "
                    + FAILED_LOAD_RETRY_DELAY.toSeconds() + " s", e);
            loadNotBefore = now.plus(FAILED_LOAD_RETRY_DELAY);
            return;
        }
        copy = StateCopy.fromSnapshot(snapshot, writesBeforeLoad);
        refreshAt = now.plus(REFRESH_AFTER_MIN)
                .plusMillis(ThreadLocalRandom.current().nextLong(REFRESH_AFTER_SPREAD.toMillis()));
        if (reason == LoadReason.CHECKSUM) {
            lastChecksumLoadAt = now;
        }
        LOGGER.fine(() -> "Loaded the network state at revision " + Long.toUnsignedString(snapshot.getRevision())
                + " (" + reason.headerValue() + ")");
    }
}
