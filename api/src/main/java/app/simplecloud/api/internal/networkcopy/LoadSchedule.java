package app.simplecloud.api.internal.networkcopy;

import org.jetbrains.annotations.Nullable;

import java.time.Duration;
import java.util.function.LongSupplier;
import java.util.random.RandomGenerator;

/**
 * When the synchronizer may or must load: the fresh load, the retry after a failed load and the spacing of loads
 * for a checksum. Used only under the synchronizer's lock.
 */
final class LoadSchedule {
    static final Duration SHORTEST_FRESH_LOAD_INTERVAL = Duration.ofMinutes(25);
    static final Duration LONGEST_FRESH_LOAD_INTERVAL = Duration.ofMinutes(35);
    static final Duration FIRST_LOAD_RETRY_DELAY = Duration.ofSeconds(5);
    static final Duration LONGEST_LOAD_RETRY_DELAY = Duration.ofMinutes(5);
    static final Duration CHECKSUM_LOAD_INTERVAL = Duration.ofMinutes(10);

    private final LongSupplier nanoClock;
    private final RandomGenerator random;
    private long lastLoadEndedAtNanos;
    private long freshLoadIntervalNanos;
    private Duration loadRetryDelay = Duration.ZERO;
    private long lastFailureAtNanos;
    // Apart from the load retry delay: the copy that a failed fresh load kept still answers, and a load after a drop
    // must not wait for the controller's outage to be over twice.
    private Duration refreshRetryDelay = Duration.ZERO;
    private long lastRefreshFailureAtNanos;
    private @Nullable Long lastChecksumLoadStartedAtNanos;
    // A copy loaded after a pulse dropped the last one may not fit the controller's pulses either, as with two
    // primaries or a wrong controller URL. Then every client would load on every pulse.
    private boolean loadedCopyAccepted = true;

    LoadSchedule(LongSupplier nanoClock, RandomGenerator random) {
        this.nanoClock = nanoClock;
        this.random = random;
    }

    /**
     * True until the retry delay after the last failure has passed. Keeps a load or a read of the network state that
     * always fails from asking the controller on every pulse, from every client.
     */
    boolean isWaitingToRetry() {
        return isWithinDelay(lastFailureAtNanos, loadRetryDelay);
    }

    /**
     * True when the copy is older than its fresh-load interval and the retry delay after the last failed fresh load
     * has passed. A fresh load limits how long a change that never reached the copy can stay wrong.
     */
    boolean isRefreshDue() {
        long nanosSinceLoad = nanoClock.getAsLong() - lastLoadEndedAtNanos;
        boolean lastLoadIsOld = nanosSinceLoad >= freshLoadIntervalNanos;
        return lastLoadIsOld && !isWithinDelay(lastRefreshFailureAtNanos, refreshRetryDelay);
    }

    /**
     * True when the last load for a checksum began at least 10 minutes ago. During a rollout two controller versions
     * can render one row differently, and then every pulse would show a checksum the loaded copy does not have.
     */
    boolean isChecksumLoadAllowed() {
        if (lastChecksumLoadStartedAtNanos == null) {
            return true;
        }
        long nanosSinceChecksumLoad = nanoClock.getAsLong() - lastChecksumLoadStartedAtNanos;
        return nanosSinceChecksumLoad >= CHECKSUM_LOAD_INTERVAL.toNanos();
    }

    /**
     * Starts the retry delay at 5 seconds, or doubles it up to 5 minutes.
     */
    void recordFailedLoad() {
        loadRetryDelay = lengthenRetryDelay(loadRetryDelay);
        lastFailureAtNanos = nanoClock.getAsLong();
    }

    /**
     * Starts the retry delay of the fresh load at 5 seconds, or doubles it up to 5 minutes. Other loads do not wait
     * for it.
     */
    void recordFailedRefresh() {
        refreshRetryDelay = lengthenRetryDelay(refreshRetryDelay);
        lastRefreshFailureAtNanos = nanoClock.getAsLong();
    }

    /**
     * A copy that replaces a dropped one keeps the retry delay until a pulse accepts it. Any other ends the delay.
     */
    void recordLoadedCopy(boolean replacesDroppedCopy) {
        lastLoadEndedAtNanos = nanoClock.getAsLong();
        // Drawn for each load, so the clients that loaded together after a history change do not load together again.
        freshLoadIntervalNanos = random.nextLong(SHORTEST_FRESH_LOAD_INTERVAL.toNanos(), LONGEST_FRESH_LOAD_INTERVAL.toNanos());
        loadedCopyAccepted = !replacesDroppedCopy;
        if (!replacesDroppedCopy) {
            loadRetryDelay = Duration.ZERO;
        }
        refreshRetryDelay = Duration.ZERO;
    }

    /**
     * The first pulse that accepts a loaded copy ends the retry delay. Later ones keep the delay of a failed fresh
     * load.
     */
    void recordAcceptedCopy() {
        if (!loadedCopyAccepted) {
            loadRetryDelay = Duration.ZERO;
            loadedCopyAccepted = true;
        }
    }

    /**
     * A copy dropped before any pulse accepted it counts as a failed load.
     */
    void recordDroppedCopy() {
        if (!loadedCopyAccepted) {
            recordFailedLoad();
            loadedCopyAccepted = true;
        }
    }

    void recordChecksumLoad() {
        lastChecksumLoadStartedAtNanos = nanoClock.getAsLong();
    }

    private boolean isWithinDelay(long failureAtNanos, Duration retryDelay) {
        if (retryDelay.isZero()) {
            return false;
        }
        long nanosSinceFailure = nanoClock.getAsLong() - failureAtNanos;
        return nanosSinceFailure < retryDelay.toNanos();
    }

    private static Duration lengthenRetryDelay(Duration retryDelay) {
        Duration nextDelay = retryDelay.isZero() ? FIRST_LOAD_RETRY_DELAY : retryDelay.multipliedBy(2);
        boolean nextDelayIsTooLong = nextDelay.compareTo(LONGEST_LOAD_RETRY_DELAY) > 0;
        return nextDelayIsTooLong ? LONGEST_LOAD_RETRY_DELAY : nextDelay;
    }
}
