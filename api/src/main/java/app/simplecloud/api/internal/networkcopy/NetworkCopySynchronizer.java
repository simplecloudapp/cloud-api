package app.simplecloud.api.internal.networkcopy;

import app.simplecloud.api.internal.nats.NatsClient;
import app.simplecloud.api.internal.nats.NatsDispatcher;
import app.simplecloud.api.internal.nats.NatsSession;
import build.buf.gen.simplecloud.controller.v2.NetworkState;
import build.buf.gen.simplecloud.controller.v2.StateBatch;
import build.buf.gen.simplecloud.controller.v2.StateCopyMode;
import build.buf.gen.simplecloud.controller.v2.StatePulse;
import com.github.benmanes.caffeine.cache.Ticker;
import com.google.protobuf.InvalidProtocolBufferException;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.time.Duration;
import java.util.Locale;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeoutException;
import java.util.logging.Logger;

/**
 * Keeps a {@link NetworkCopy} current. The controller sends each change as a batch, and every five seconds a pulse
 * that names the newest revision, its checksum and whether clients keep a copy at all. When a batch or a pulse
 * does not fit the copy, the copy is discarded and the whole network is loaded again.
 *
 * <p>At the start it loads the network at once instead of waiting for a pulse, so that the first reads can use the
 * copy. Batches that arrive during a load wait for it. They then continue from the loaded revision.
 */
public final class NetworkCopySynchronizer implements AutoCloseable {

    private static final Logger LOGGER = Logger.getLogger(NetworkCopySynchronizer.class.getName());
    private static final Duration LONGEST_LOAD_DELAY = Duration.ofSeconds(3);
    private static final Duration SHORTEST_LOAD_INTERVAL = Duration.ofSeconds(30);

    private final NetworkCopy networkCopy;
    private final NatsClient natsClient;
    private final SnapshotLoader snapshotLoader;
    private final String networkId;
    private final Duration longestLoadDelay;
    private final Ticker ticker;
    // Not a virtual thread. It would block its carrier thread, because it loads inside a lock.
    private final Thread startThread = Thread.ofPlatform()
            .daemon()
            .name("simplecloud-network-copy-start")
            .unstarted(this::loadAtStart);

    private @Nullable Long lastLoadAtNanos;
    private boolean problemReported;

    public NetworkCopySynchronizer(
            NetworkCopy networkCopy,
            NatsClient natsClient,
            SnapshotLoader snapshotLoader,
            String networkId
    ) {
        this(networkCopy, natsClient, snapshotLoader, networkId, LONGEST_LOAD_DELAY, Ticker.systemTicker());
    }

    NetworkCopySynchronizer(
            NetworkCopy networkCopy,
            NatsClient natsClient,
            SnapshotLoader snapshotLoader,
            String networkId,
            Duration longestLoadDelay,
            Ticker ticker
    ) {
        this.networkCopy = networkCopy;
        this.natsClient = natsClient;
        this.snapshotLoader = snapshotLoader;
        // The subjects of the controller contain it in lower case.
        this.networkId = networkId.toLowerCase(Locale.ROOT);
        this.longestLoadDelay = longestLoadDelay;
        this.ticker = ticker;
    }

    public void start() {
        // One dispatcher for both, because a pulse comes after the batches it counts.
        NatsDispatcher dispatcher = natsClient.openDispatcher();
        dispatcher.subscribe(networkId + ".state.v1.batch", message -> handleBatch(message.getData()));
        dispatcher.subscribe(networkId + ".state.v1.pulse", message -> handlePulse(message.getData()));
        startThread.start();
    }

    /** Ends the start, if it still runs. The subscriptions end with the NATS client. */
    @Override
    public void close() {
        startThread.interrupt();
    }

    private void loadAtStart() {
        try {
            // A batch sent between the load and the subscription would be lost.
            natsClient.awaitSubscriptions();
            loadUnlessPulseWasFaster();
        } catch (InterruptedException closed) {
            Thread.currentThread().interrupt();
        } catch (IOException | TimeoutException | RuntimeException failure) {
            LOGGER.info("The network copy could not be loaded at the start. A pulse will load it later: " + failure);
        } finally {
            networkCopy.finishStart();
        }
    }

    private synchronized void loadUnlessPulseWasFaster() throws IOException, InterruptedException {
        if (lastLoadAtNanos == null) {
            load();
        }
    }

    // Synchronized, because handlers can overlap when the NATS connection is replaced.
    private synchronized void handleBatch(byte[] data) {
        NetworkRows rows = networkCopy.getRows();
        if (rows == null) {
            // The next load brings these changes.
            return;
        }
        try {
            applyBatch(rows, StateBatch.parseFrom(data));
        } catch (InvalidProtocolBufferException | RuntimeException failure) {
            // A runtime exception means that a row has a value that this version does not know.
            discardAfterUnreadableData(failure);
        }
    }

    private void applyBatch(NetworkRows rows, StateBatch batch) {
        StateRevision batchStart = new StateRevision(batch.getHistoryId(), batch.getBaseRevision());
        StateRevision batchEnd = new StateRevision(batch.getHistoryId(), batch.getRevision());
        if (!batchEnd.hasSameHistoryAs(rows.revision())) {
            networkCopy.discard(LoadReason.OTHER_HISTORY);
            return;
        }
        if (batchStart.isAfter(rows.revision())) {
            networkCopy.discard(LoadReason.MISSED_BATCH);
            return;
        }
        if (rows.revision().includes(batchEnd)) {
            return;
        }
        networkCopy.storeContents(new NetworkContents(networkId, rows.createWithBatch(batch)));
    }

    private synchronized void handlePulse(byte[] data) {
        try {
            applyPulse(StatePulse.parseFrom(data));
        } catch (InvalidProtocolBufferException | RuntimeException failure) {
            discardAfterUnreadableData(failure);
        }
    }

    private void applyPulse(StatePulse pulse) {
        if (!requiresCopy(pulse.getCopyMode())) {
            // If copies are switched on again, the client starts anew.
            networkCopy.discard(LoadReason.START);
            return;
        }
        NetworkRows rows = networkCopy.getRows();
        if (rows == null) {
            loadIfDue();
            return;
        }
        LoadReason mismatch = findMismatch(rows, pulse);
        if (mismatch != null) {
            discardMismatchedCopy(mismatch, rows.revision());
            loadIfDue();
            return;
        }
        confirmWithNewMetrics(rows, pulse);
    }

    /** In sync mode, clients keep a copy but still read from the controller. */
    private static boolean requiresCopy(StateCopyMode mode) {
        return mode == StateCopyMode.STATE_COPY_MODE_SYNC || mode == StateCopyMode.STATE_COPY_MODE_ANSWER;
    }

    private static @Nullable LoadReason findMismatch(NetworkRows rows, StatePulse pulse) {
        StateRevision newestRevision = new StateRevision(pulse.getHistoryId(), pulse.getRevision());
        if (!newestRevision.hasSameHistoryAs(rows.revision())) {
            return LoadReason.OTHER_HISTORY;
        }
        if (newestRevision.isAfter(rows.revision())) {
            return LoadReason.MISSED_BATCH;
        }
        // A copy loaded a moment ago can be newer than the pulse. The checksum then belongs to older rows.
        boolean checksumApplies = pulse.hasChecksum() && newestRevision.equals(rows.revision());
        if (!checksumApplies) {
            return null;
        }
        boolean checksumMatches = pulse.getChecksum() == rows.calculateChecksum();
        return checksumMatches ? null : LoadReason.WRONG_CHECKSUM;
    }

    private void discardMismatchedCopy(LoadReason mismatch, StateRevision revision) {
        // The other mismatches are normal, for example after a lost connection.
        if (mismatch == LoadReason.WRONG_CHECKSUM) {
            reportProblem("The network copy differs from the controller at " + revision);
        }
        networkCopy.discard(mismatch);
    }

    private void confirmWithNewMetrics(NetworkRows rows, StatePulse pulse) {
        NetworkContents contents = new NetworkContents(networkId, rows.createWithMetrics(pulse.getMetricsList()));
        networkCopy.storeConfirmedContents(contents, createConfirmation(natsClient.findSession(), pulse.getCopyMode()));
        problemReported = false;
    }

    /** A network that cannot be loaded, or is wrong every time, must not keep the controller busy. */
    private void loadIfDue() {
        if (lastLoadAtNanos != null && ticker.read() - lastLoadAtNanos < SHORTEST_LOAD_INTERVAL.toNanos()) {
            return;
        }
        try {
            waitRandomly();
            load();
        } catch (IOException failure) {
            reportProblem("The network copy could not be loaded: " + failure);
        } catch (InterruptedException clientClosed) {
            Thread.currentThread().interrupt();
        }
    }

    /** Clients often lose their copies at the same moment. They should not all load at once. */
    private void waitRandomly() throws InterruptedException {
        Thread.sleep(ThreadLocalRandom.current().nextLong(longestLoadDelay.toMillis() + 1));
    }

    private void load() throws IOException, InterruptedException {
        lastLoadAtNanos = ticker.read();
        // Read before the load. If the connection breaks meanwhile, batches can be missing.
        NatsSession session = natsClient.findSession();
        NetworkState snapshot = snapshotLoader.load(networkCopy.getNextLoadReason());
        if (snapshot == null) {
            return;
        }
        NetworkContents contents = new NetworkContents(networkId, NetworkRows.createFrom(snapshot));
        networkCopy.storeConfirmedContents(contents, createConfirmation(session, snapshot.getCopyMode()));
    }

    private NetworkCopyConfirmation createConfirmation(@Nullable NatsSession session, StateCopyMode mode) {
        return new NetworkCopyConfirmation(session, mode, ticker.read());
    }

    private void discardAfterUnreadableData(Exception failure) {
        reportProblem("Data for the network copy could not be read: " + failure);
        networkCopy.discard(LoadReason.UNREADABLE);
    }

    /** Warns once until the copy is right again, because the next pulse follows after a few seconds. */
    private void reportProblem(String problem) {
        if (problemReported) {
            return;
        }
        problemReported = true;
        LOGGER.warning(problem + ". Reading over HTTP until it is right again.");
    }
}
