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
        if (loadRetryDelay.isZero()) {
            return false;
        }
        long nanosSinceFailure = nanoClock.getAsLong() - lastFailureAtNanos;
        return nanosSinceFailure < loadRetryDelay.toNanos();
    }

    /**
     * True when the copy is older than its fresh-load interval and no retry is pending. A fresh load limits how long
     * a change that never reached the copy can stay wrong.
     */
    boolean isRefreshDue() {
        long nanosSinceLoad = nanoClock.getAsLong() - lastLoadEndedAtNanos;
        boolean lastLoadIsOld = nanosSinceLoad >= freshLoadIntervalNanos;
        return lastLoadIsOld && !isWaitingToRetry();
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
        Duration doubledDelay = loadRetryDelay.multipliedBy(2);
        Duration nextDelay = loadRetryDelay.isZero() ? FIRST_LOAD_RETRY_DELAY : doubledDelay;
        boolean nextDelayIsTooLong = nextDelay.compareTo(LONGEST_LOAD_RETRY_DELAY) > 0;
        loadRetryDelay = nextDelayIsTooLong ? LONGEST_LOAD_RETRY_DELAY : nextDelay;
        lastFailureAtNanos = nanoClock.getAsLong();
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
}
