package app.simplecloud.api.internal.networkcopy;

import org.jetbrains.annotations.Nullable;

import java.time.Duration;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Decides when the next snapshot load may start and why.
 *
 * <p>Loads that no pulse confirmed, because they failed or a pulse contradicted their copy, make the next load wait
 * longer: 5, 10, 20 and then 30 seconds. Every load but the very first waits a random delay of up to three seconds,
 * so that the clients of a network do not all load at once. A healthy copy is reloaded every 25 to 35 minutes.
 */
final class LoadSchedule {

    private final NetworkCopyTimings timings;
    private @Nullable LoadReason requestedReason;
    private long loadsStarted;
    private int loadsSinceConfirmedLoad;
    private boolean lastLoadSucceeded;
    private long lastLoadEndedNanos;
    private long refreshDueNanos;
    private boolean stopped;

    LoadSchedule(NetworkCopyTimings timings) {
        this.timings = timings;
    }

    /**
     * Asks for a load. While a load is already requested, the first reason stays: it is the one the Controller logs.
     */
    void request(LoadReason reason) {
        if (stopped) {
            return;
        }
        if (requestedReason != null) {
            return;
        }
        requestedReason = reason;
    }

    /**
     * Withdraws the requested load, because copies are off. The first load stays requested: the first reads wait
     * until it ends, and in off mode the Controller answers it at once with no content.
     */
    void cancelRequest() {
        if (loadsStarted == 0) {
            return;
        }
        requestedReason = null;
    }

    /**
     * Stops all loads for good, because the Controller refused this client the network state.
     */
    void stop() {
        stopped = true;
        requestedReason = null;
    }

    boolean isLoadDue() {
        if (requestedReason == null) {
            return false;
        }
        if (loadsSinceConfirmedLoad == 0) {
            return true;
        }
        return System.nanoTime() - lastLoadEndedNanos >= backoff().toNanos();
    }

    /**
     * Starts the requested load. Call only while {@link #isLoadDue()}.
     */
    Load startLoad() {
        LoadReason reason = requestedReason;
        requestedReason = null;
        Duration delay = loadsStarted == 0 ? Duration.ZERO : randomDelay();
        loadsStarted++;
        loadsSinceConfirmedLoad++;
        return new Load(loadsStarted, reason, delay);
    }

    void noteLoadSucceeded() {
        lastLoadEndedNanos = System.nanoTime();
        lastLoadSucceeded = true;
        refreshDueNanos = lastLoadEndedNanos + randomRefreshInterval().toNanos();
    }

    void noteLoadFailed() {
        lastLoadEndedNanos = System.nanoTime();
        lastLoadSucceeded = false;
    }

    /**
     * Takes note that a pulse confirmed the copy. If the copy came from the last load, the next load needs no pause.
     */
    void noteCopyConfirmed() {
        if (lastLoadSucceeded) {
            loadsSinceConfirmedLoad = 0;
        }
    }

    /**
     * Whether the periodic reload is due. Ask only while the client holds a copy.
     */
    boolean isRefreshDue() {
        return System.nanoTime() - refreshDueNanos >= 0;
    }

    long loadsStarted() {
        return loadsStarted;
    }

    private Duration backoff() {
        List<Duration> pauses = timings.loadBackoff();
        return pauses.get(Math.min(loadsSinceConfirmedLoad, pauses.size()) - 1);
    }

    private Duration randomDelay() {
        return Duration.ofNanos(ThreadLocalRandom.current().nextLong(timings.maxLoadDelay().toNanos() + 1));
    }

    private Duration randomRefreshInterval() {
        long spreadNanos = timings.maxRefreshInterval().minus(timings.minRefreshInterval()).toNanos();
        return timings.minRefreshInterval().plusNanos(ThreadLocalRandom.current().nextLong(spreadNanos + 1));
    }
}
