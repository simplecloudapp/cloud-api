package app.simplecloud.api.internal.networkcopy;

import org.jetbrains.annotations.Nullable;

import java.time.Duration;
import java.util.function.LongSupplier;
import java.util.random.RandomGenerator;

final class LoadSchedule {
    static final Duration SHORTEST_REFRESH_INTERVAL = Duration.ofMinutes(25);
    static final Duration LONGEST_REFRESH_INTERVAL = Duration.ofMinutes(35);
    static final Duration SHORTEST_LOAD_RETRY_DELAY = Duration.ofSeconds(5);
    static final Duration LONGEST_LOAD_RETRY_DELAY = Duration.ofMinutes(5);
    static final Duration CHECKSUM_LOAD_INTERVAL = Duration.ofMinutes(10);

    private final LongSupplier nanoClock;
    private final RandomGenerator random;
    private long lastLoadEndedAtNanos;
    private long refreshIntervalNanos;
    private Duration loadRetryDelay = Duration.ZERO;
    private long lastFailureAtNanos;
    // A failed refresh must not delay recovery if the copy later becomes unusable.
    private Duration refreshRetryDelay = Duration.ZERO;
    private long lastRefreshFailureAtNanos;
    private @Nullable Long lastChecksumLoadStartedAtNanos;
    private boolean awaitingConfirmation;

    LoadSchedule(LongSupplier nanoClock, RandomGenerator random) {
        this.nanoClock = nanoClock;
        this.random = random;
    }

    boolean canLoad(LoadReason reason) {
        if (isWithinDelay(lastFailureAtNanos, loadRetryDelay)) {
            return false;
        }
        return reason != LoadReason.CHECKSUM || isChecksumLoadAllowed();
    }

    boolean isRefreshDue() {
        long nanosSinceLoad = nanoClock.getAsLong() - lastLoadEndedAtNanos;
        boolean lastLoadIsOld = nanosSinceLoad >= refreshIntervalNanos;
        return lastLoadIsOld && !isWithinDelay(lastRefreshFailureAtNanos, refreshRetryDelay);
    }

    // During a rolling update two Controller versions can produce different checksums on every pulse.
    boolean isChecksumLoadAllowed() {
        if (lastChecksumLoadStartedAtNanos == null) {
            return true;
        }
        long nanosSinceChecksumLoad = nanoClock.getAsLong() - lastChecksumLoadStartedAtNanos;
        return nanosSinceChecksumLoad >= CHECKSUM_LOAD_INTERVAL.toNanos();
    }

    void recordFailedLoad() {
        loadRetryDelay = lengthenRetryDelay(loadRetryDelay);
        lastFailureAtNanos = nanoClock.getAsLong();
    }

    void recordFailedRefresh() {
        refreshRetryDelay = lengthenRetryDelay(refreshRetryDelay);
        lastRefreshFailureAtNanos = nanoClock.getAsLong();
    }

    void recordLoadedCopy(LoadReason reason) {
        lastLoadEndedAtNanos = nanoClock.getAsLong();
        refreshIntervalNanos = random.nextLong(SHORTEST_REFRESH_INTERVAL.toNanos(), LONGEST_REFRESH_INTERVAL.toNanos());
        refreshRetryDelay = Duration.ZERO;
        awaitingConfirmation = reason != LoadReason.START && reason != LoadReason.REFRESH;
        if (!awaitingConfirmation) {
            loadRetryDelay = Duration.ZERO;
        }
    }

    void recordAcceptedCopy() {
        if (awaitingConfirmation) {
            loadRetryDelay = Duration.ZERO;
            awaitingConfirmation = false;
        }
    }

    void recordDroppedCopy(LoadReason reason) {
        // If a replacement also disagrees with the relay, retrying on every pulse would overload the Controller.
        boolean copyContradictsRelay = switch (reason) {
            case HISTORY, GAP, CHECKSUM, UNREADABLE -> true;
            case START, INTERRUPTION, REFRESH, NO_REVISION -> false;
        };
        if (awaitingConfirmation && copyContradictsRelay) {
            recordFailedLoad();
            awaitingConfirmation = false;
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
        Duration nextDelay = retryDelay.isZero() ? SHORTEST_LOAD_RETRY_DELAY : retryDelay.multipliedBy(2);
        boolean nextDelayIsTooLong = nextDelay.compareTo(LONGEST_LOAD_RETRY_DELAY) > 0;
        return nextDelayIsTooLong ? LONGEST_LOAD_RETRY_DELAY : nextDelay;
    }
}
