package app.simplecloud.api.internal.networkcopy;

import app.simplecloud.api.CloudApiException;
import io.nats.client.Connection;
import io.nats.client.ConnectionListener;
import io.nats.client.Dispatcher;
import io.nats.client.Message;
import okhttp3.OkHttpClient;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Keeps the network copy in step with the Controller. It applies the batches and pulses the Controller publishes on
 * NATS, loads a snapshot over HTTP when the copy is missing or wrong, and decides whether the copy may answer reads.
 *
 * <p>The protocol is the Controller's, described in its {@code docs/network-state-copies.md}. NATS delivers the
 * batches and pulses of the network in order on one dispatcher thread. Each load runs on its own thread. This
 * object's lock guards all state and is never held while waiting.
 */
public final class NatsNetworkCopySynchronizer implements NetworkCopySynchronizer {

    private static final Logger LOGGER = Logger.getLogger(NatsNetworkCopySynchronizer.class.getName());
    private static final Duration FLUSH_TIMEOUT = Duration.ofSeconds(2);
    private static final Duration SUBSCRIPTION_RETRY_INTERVAL = Duration.ofMillis(200);

    private final String networkId;
    private final Connection natsConnection;
    private final NetworkStateLoader stateLoader;
    private final NetworkCopyTimings timings;
    private final CompletableFuture<Void> startup;
    private final LoadSchedule loadSchedule;
    private final RevisionWaiters waiters;
    private final List<Batch> batchesDuringLoad;

    private @Nullable Dispatcher stateDispatcher;
    private boolean subscriptionsConfirmed;
    private CopyMode mode;
    private @Nullable NetworkCopy copy;
    // The number of the load whose snapshot the copy grew from.
    private long copyLoadNumber;
    private long confirmedUntilNanos;
    private boolean interruptedSinceConfirmation;
    private @Nullable Load currentLoad;
    // Whether the copy was dropped or the connection interrupted while the current load ran.
    private boolean loadDisturbed;
    // A revision the copy must show before it answers again, because a write or event stopped waiting for it.
    private @Nullable StateRevision requiredRevision;
    // The copy must grow from this load or a later one, because a write named no revision.
    private long requiredLoadNumber;
    private long lastChecksumLoadNanos;
    private long answeringBlockedUntilNanos;
    private boolean closed;

    NatsNetworkCopySynchronizer(
            String networkId,
            Connection natsConnection,
            NetworkStateLoader stateLoader,
            NetworkCopyTimings timings
    ) {
        this.networkId = networkId;
        this.natsConnection = natsConnection;
        this.stateLoader = stateLoader;
        this.timings = timings;
        this.startup = new CompletableFuture<>();
        this.loadSchedule = new LoadSchedule(timings);
        this.waiters = new RevisionWaiters();
        this.batchesDuringLoad = new ArrayList<>();
        // Off until the first snapshot or pulse names the network's mode.
        this.mode = CopyMode.OFF;
        long now = System.nanoTime();
        this.confirmedUntilNanos = now;
        this.answeringBlockedUntilNanos = now;
        // As if the last checksum load were long ago.
        this.lastChecksumLoadNanos = now - timings.checksumQuietPeriod().toNanos();
    }

    /**
     * Creates a synchronizer that loads snapshots from the Controller at {@code controllerUrl} through
     * {@code httpClient}, with the waits and intervals of the Controller's protocol.
     */
    public static NatsNetworkCopySynchronizer create(
            String networkId,
            String networkSecret,
            Connection natsConnection,
            OkHttpClient httpClient,
            String controllerUrl
    ) {
        NetworkStateLoader stateLoader =
                new HttpNetworkStateLoader(httpClient, controllerUrl, networkId, networkSecret);
        return new NatsNetworkCopySynchronizer(networkId, natsConnection, stateLoader, NetworkCopyTimings.STANDARD);
    }

    /**
     * Subscribes to the network's batches and pulses, then loads the first snapshot as soon as the broker confirms
     * the subscriptions or the first pulse arrives. Both subjects share one dispatcher, so their messages arrive in
     * the order the Controller published them.
     */
    public void start() {
        Dispatcher dispatcher = natsConnection.createDispatcher(null);
        dispatcher.subscribe(networkId + ".state.v1.batch", this::handleBatchMessage);
        dispatcher.subscribe(networkId + ".state.v1.pulse", this::handlePulseMessage);
        synchronized (this) {
            stateDispatcher = dispatcher;
            loadSchedule.request(LoadReason.START);
        }
        Thread.ofVirtual().name("simplecloud-network-copy-startup").start(this::endStartupWhenTimeIsUp);
        Thread.ofVirtual().name("simplecloud-network-copy-subscriptions").start(this::confirmSubscriptions);
    }

    @Override
    public CompletableFuture<Void> awaitStartup() {
        return startup;
    }

    @Override
    public synchronized boolean isCopyAnswering() {
        if (mode != CopyMode.ANSWER) {
            return false;
        }
        if (copy == null) {
            return false;
        }
        if (hasPassed(confirmedUntilNanos)) {
            return false;
        }
        if (natsConnection.getStatus() != Connection.Status.CONNECTED) {
            return false;
        }
        if (requiredRevision != null) {
            return false;
        }
        if (copyLoadNumber < requiredLoadNumber) {
            return false;
        }
        // After a second checksum fault within the quiet period, the copy keeps loading, but reads use HTTP.
        if (!hasPassed(answeringBlockedUntilNanos)) {
            return false;
        }
        return true;
    }

    @Override
    public synchronized CompletableFuture<NetworkCopy> getAnsweringCopy() {
        if (!isCopyAnswering()) {
            return CompletableFuture.failedFuture(new CloudApiException(
                    CloudApiException.Reason.UNAVAILABLE,
                    "The network copy stopped answering during the read"
            ));
        }
        return CompletableFuture.completedFuture(copy);
    }

    @Override
    public void awaitWrite(@Nullable StateRevision writeRevision) {
        if (writeRevision == null) {
            requireNewSnapshot();
            return;
        }
        awaitCopyShowing(writeRevision);
    }

    @Override
    public void awaitEvent(@Nullable StateRevision eventRevision) {
        if (eventRevision == null) {
            return;
        }
        awaitCopyShowing(eventRevision);
    }

    /**
     * Takes note of an event of any NATS connection the shared connection manager opens. A connection that went
     * down may have lost batches, so the copy answers again only after a pulse confirms it.
     */
    public void handleConnectionEvent(ConnectionListener.Events event) {
        switch (event) {
            case DISCONNECTED, RECONNECTED, CLOSED -> noteInterruption();
            default -> {
                // The other events lose no messages.
            }
        }
    }

    /**
     * Stops keeping the copy. Reads use HTTP from now on, and waiting writes and events go on at once.
     */
    public void close() {
        Dispatcher dispatcher;
        synchronized (this) {
            closed = true;
            copy = null;
            dispatcher = stateDispatcher;
            waiters.releaseAll();
        }
        startup.complete(null);
        closeQuietly(dispatcher);
    }

    // The reads that wait for the startup go on in this thread, so a slow plugin callback delays no other work.
    private void endStartupWhenTimeIsUp() {
        pause(timings.startupWait());
        startup.complete(null);
    }

    private void confirmSubscriptions() {
        while (!isClosed()) {
            boolean brokerAnswered = flushNatsConnection();
            if (brokerAnswered) {
                markSubscriptionsConfirmed();
                return;
            }
            pause(SUBSCRIPTION_RETRY_INTERVAL);
        }
    }

    /**
     * Returns whether the broker answered a ping. It answers only after it has processed the subscriptions sent
     * before.
     */
    private boolean flushNatsConnection() {
        try {
            natsConnection.flush(FLUSH_TIMEOUT);
            return true;
        } catch (TimeoutException | RuntimeException notConnected) {
            return false;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        }
    }

    private synchronized void markSubscriptionsConfirmed() {
        subscriptionsConfirmed = true;
        startLoadIfDue();
    }

    private void handleBatchMessage(Message message) {
        Batch batch;
        try {
            batch = StateMessages.readBatch(message.getData());
        } catch (UnreadableStateException e) {
            dropUnreadableCopy(e);
            return;
        }
        applyBatch(batch);
    }

    private void handlePulseMessage(Message message) {
        Pulse pulse;
        try {
            pulse = StateMessages.readPulse(message.getData());
        } catch (UnreadableStateException e) {
            dropUnreadableCopy(e);
            return;
        }
        applyPulse(pulse);
    }

    private synchronized void applyBatch(Batch batch) {
        if (closed) {
            return;
        }
        // The snapshot of the load in flight may be older than this batch, so the batch is applied to it as well.
        if (currentLoad != null) {
            batchesDuringLoad.add(batch);
        }
        applyToCopy(batch);
    }

    private synchronized void applyPulse(Pulse pulse) {
        if (closed) {
            return;
        }
        // The broker delivered a pulse, so it has the subscriptions.
        subscriptionsConfirmed = true;
        mode = pulse.mode();
        if (mode == CopyMode.OFF) {
            stopKeepingCopy();
        } else {
            checkCopyAgainst(pulse);
        }
        startLoadIfDue();
    }

    private void checkCopyAgainst(Pulse pulse) {
        if (copy != null) {
            compareCopyWith(pulse);
        }
        if (currentLoad == null) {
            requestStartOrRefresh();
        }
    }

    private void compareCopyWith(Pulse pulse) {
        StateRevision copyRevision = copy.revision();
        if (!pulse.revision().isSameHistory(copyRevision)) {
            dropCopy(LoadReason.HISTORY);
            return;
        }
        if (!copyRevision.includes(pulse.revision())) {
            dropCopy(reasonForMissedBatch());
            return;
        }
        // A snapshot can be ahead of the pulses until the Controller relays its revision.
        if (!pulse.revision().includes(copyRevision)) {
            return;
        }
        if (pulse.checksum().isPresent() && pulse.checksum().getAsLong() != copy.checksum()) {
            dropCopyWithWrongChecksum();
            return;
        }
        confirmCopy(pulse.metrics());
    }

    private void confirmCopy(List<ServerMetrics> metrics) {
        copy = copy.withMetrics(metrics);
        confirmedUntilNanos = nanosFromNow(timings.confirmationLifetime());
        interruptedSinceConfirmation = false;
        loadSchedule.noteCopyConfirmed();
    }

    /**
     * Asks for a snapshot when the client has no copy, for example because copies were off until now, or when the
     * healthy copy is due for its periodic reload. The copy keeps answering during that reload.
     */
    private void requestStartOrRefresh() {
        if (copy == null) {
            loadSchedule.request(LoadReason.START);
            return;
        }
        if (loadSchedule.isRefreshDue()) {
            loadSchedule.request(LoadReason.REFRESH);
        }
    }

    /**
     * Applies a batch to the copy, or drops the copy when the batch shows that the copy missed a change.
     */
    private void applyToCopy(Batch batch) {
        if (copy == null) {
            return;
        }
        StateRevision copyRevision = copy.revision();
        if (!batch.revision().isSameHistory(copyRevision)) {
            dropCopy(LoadReason.HISTORY);
            return;
        }
        // Delivered twice, or already part of the snapshot.
        if (copyRevision.includes(batch.revision())) {
            return;
        }
        if (Long.compareUnsigned(batch.baseRevisionNumber(), copyRevision.revisionNumber()) > 0) {
            dropCopy(reasonForMissedBatch());
            return;
        }
        copy = copy.withBatch(batch);
        noteCopyAdvanced();
    }

    /**
     * Lets the writes and events go on whose change the copy now shows, and lifts the requirement it fulfils.
     */
    private void noteCopyAdvanced() {
        waiters.releaseShownBy(copy);
        if (requiredRevision != null && copy.shows(requiredRevision)) {
            requiredRevision = null;
        }
    }

    private LoadReason reasonForMissedBatch() {
        if (interruptedSinceConfirmation) {
            return LoadReason.INTERRUPTION;
        }
        return LoadReason.GAP;
    }

    private void dropCopyWithWrongChecksum() {
        long now = System.nanoTime();
        // A second fault within the quiet period keeps reads on HTTP until the period has passed after this load.
        if (now - lastChecksumLoadNanos < timings.checksumQuietPeriod().toNanos()) {
            answeringBlockedUntilNanos = now + timings.checksumQuietPeriod().toNanos();
        }
        lastChecksumLoadNanos = now;
        LOGGER.warning("The network copy of " + networkId
                + " differs from the Controller's checksum; loading it again");
        dropCopy(LoadReason.CHECKSUM);
    }

    private synchronized void dropUnreadableCopy(UnreadableStateException e) {
        if (closed) {
            return;
        }
        LOGGER.log(Level.WARNING, "Could not read a network state message of " + networkId
                + "; reads use HTTP until a new snapshot arrives", e);
        dropCopy(LoadReason.UNREADABLE);
    }

    private void dropCopy(LoadReason reason) {
        discardCopy();
        // A load in flight brings a new copy anyway.
        if (currentLoad == null) {
            loadSchedule.request(reason);
        }
    }

    private void stopKeepingCopy() {
        discardCopy();
        loadSchedule.cancelRequest();
    }

    private void discardCopy() {
        copy = null;
        confirmedUntilNanos = System.nanoTime();
        loadDisturbed = true;
    }

    private synchronized void noteInterruption() {
        interruptedSinceConfirmation = true;
        confirmedUntilNanos = System.nanoTime();
        loadDisturbed = true;
    }

    private void awaitCopyShowing(StateRevision revision) {
        if (!isCopyAnswering()) {
            requireCopyShowing(revision);
            return;
        }
        CompletableFuture<Void> shown = addWaiter(revision);
        boolean shownInTime = waitAtMost(shown, timings.changeWait());
        if (!shownInTime) {
            removeWaiter(shown);
            requireCopyShowing(revision);
        }
    }

    private synchronized CompletableFuture<Void> addWaiter(StateRevision revision) {
        if (copy != null && copy.shows(revision)) {
            return CompletableFuture.completedFuture(null);
        }
        return waiters.add(revision);
    }

    private synchronized void removeWaiter(CompletableFuture<Void> waiter) {
        waiters.remove(waiter);
    }

    /**
     * Keeps reads on HTTP until the copy shows the revision.
     */
    private synchronized void requireCopyShowing(StateRevision revision) {
        if (copy != null && copy.shows(revision)) {
            return;
        }
        if (requiredRevision == null || !requiredRevision.includes(revision)) {
            requiredRevision = revision;
        }
    }

    /**
     * Keeps reads on HTTP until a snapshot loaded after this call arrives. Without a copy and without a load in
     * flight, the next load starts after this call anyway.
     */
    private synchronized void requireNewSnapshot() {
        requiredLoadNumber = loadSchedule.loadsStarted() + 1;
        if (copy != null || currentLoad != null) {
            loadSchedule.request(LoadReason.NO_REVISION);
        }
    }

    /**
     * Starts the requested load when it is due. Apart from the first load, this happens only on pulses, so the
     * Controller's pulses pace the loads.
     */
    private void startLoadIfDue() {
        if (closed) {
            return;
        }
        // Until the broker has the subscriptions, batches after the snapshot could be lost.
        if (!subscriptionsConfirmed) {
            return;
        }
        if (currentLoad != null) {
            return;
        }
        if (!loadSchedule.isLoadDue()) {
            return;
        }
        Load load = loadSchedule.startLoad();
        currentLoad = load;
        loadDisturbed = false;
        Thread.ofVirtual().name("simplecloud-network-copy-load").start(() -> runLoad(load));
    }

    private void runLoad(Load load) {
        try {
            pause(load.delay());
            Optional<Snapshot> snapshot = stateLoader.load(load.reason());
            if (snapshot.isPresent()) {
                NetworkCopy loadedCopy = NetworkCopy.of(networkId, snapshot.get());
                finishLoad(load, snapshot.get().mode(), loadedCopy);
            } else {
                finishLoadWithCopiesOff();
            }
        } catch (LoadRefusedException e) {
            stopLoading(e);
        } catch (UnreadableStateException e) {
            failLoad(load, LoadReason.UNREADABLE, e);
        } catch (IOException | RuntimeException e) {
            failLoad(load, load.reason(), e);
        } finally {
            startup.complete(null);
        }
    }

    private synchronized void finishLoad(Load load, CopyMode loadedMode, NetworkCopy loadedCopy) {
        List<Batch> batchesToReplay = List.copyOf(batchesDuringLoad);
        endLoad();
        loadSchedule.noteLoadSucceeded();
        if (closed) {
            return;
        }
        mode = loadedMode;
        copy = loadedCopy;
        copyLoadNumber = load.number();
        for (Batch batch : batchesToReplay) {
            applyToCopy(batch);
        }
        // A batch showed that the snapshot misses a change. The next pulse starts another load.
        if (copy == null) {
            return;
        }
        // Nothing that could make the snapshot wrong happened during the load, so it answers until the first pulse.
        if (!loadDisturbed) {
            confirmedUntilNanos = nanosFromNow(timings.confirmationLifetime());
        }
        noteCopyAdvanced();
    }

    private synchronized void finishLoadWithCopiesOff() {
        endLoad();
        loadSchedule.noteLoadSucceeded();
        if (closed) {
            return;
        }
        mode = CopyMode.OFF;
        stopKeepingCopy();
    }

    private synchronized void failLoad(Load load, LoadReason retryReason, Exception cause) {
        endLoad();
        loadSchedule.noteLoadFailed();
        if (closed) {
            return;
        }
        loadSchedule.request(retryReason);
        LOGGER.warning("Could not load the network state of " + networkId + " (reason " + load.reason().headerValue()
                + "); reads use HTTP until a later load succeeds: " + cause);
    }

    private synchronized void stopLoading(LoadRefusedException cause) {
        endLoad();
        loadSchedule.stop();
        if (closed) {
            return;
        }
        discardCopy();
        LOGGER.warning("The Controller refused the network state of " + networkId
                + "; this client keeps no copy and reads over HTTP: " + cause.getMessage());
    }

    private void endLoad() {
        currentLoad = null;
        batchesDuringLoad.clear();
    }

    private synchronized boolean isClosed() {
        return closed;
    }

    private void closeQuietly(@Nullable Dispatcher dispatcher) {
        if (dispatcher == null) {
            return;
        }
        try {
            natsConnection.closeDispatcher(dispatcher);
        } catch (RuntimeException e) {
            LOGGER.log(Level.FINE, "Could not close the network state dispatcher", e);
        }
    }

    private static boolean waitAtMost(CompletableFuture<Void> waiter, Duration timeout) {
        try {
            waiter.get(timeout.toNanos(), TimeUnit.NANOSECONDS);
            return true;
        } catch (TimeoutException | ExecutionException e) {
            return false;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        }
    }

    private static void pause(Duration duration) {
        try {
            Thread.sleep(duration);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private static boolean hasPassed(long deadlineNanos) {
        return System.nanoTime() - deadlineNanos >= 0;
    }

    private static long nanosFromNow(Duration duration) {
        return System.nanoTime() + duration.toNanos();
    }
}
