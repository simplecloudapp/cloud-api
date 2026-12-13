package app.simplecloud.api.internal.networkcopy;

import java.time.Duration;
import java.util.function.LongSupplier;
import java.util.random.RandomGenerator;

final class LoadSchedule {
    static final Duration SHORTEST_REFRESH_INTERVAL = Duration.ofMinutes(25);
    static final Duration LONGEST_REFRESH_INTERVAL = Duration.ofMinutes(35);
    static final Duration SHORTEST_LOAD_RETRY_DELAY = Duration.ofSeconds(5);
    static final Duration LONGEST_LOAD_RETRY_DELAY = Duration.ofMinutes(5);

    private final LongSupplier nanoClock;
    private final RandomGenerator random;
    private long nextRefreshAtNanos;
    private Duration loadRetryDelay = Duration.ZERO;
    private long lastFailureAtNanos;
    private boolean awaitingConfirmation;

    LoadSchedule(LongSupplier nanoClock, RandomGenerator random) {
        this.nanoClock = nanoClock;
        this.random = random;
    }

    boolean isWaitingToRetry() {
        return !loadRetryDelay.isZero() && nanoClock.getAsLong() - lastFailureAtNanos < loadRetryDelay.toNanos();
    }

    boolean isRefreshDue() {
        return nanoClock.getAsLong() - nextRefreshAtNanos >= 0;
    }

    void scheduleNextRefresh() {
        long interval = random.nextLong(SHORTEST_REFRESH_INTERVAL.toNanos(), LONGEST_REFRESH_INTERVAL.toNanos());
        nextRefreshAtNanos = nanoClock.getAsLong() + interval;
    }

    void recordFailedLoad() {
        loadRetryDelay = lengthenRetryDelay(loadRetryDelay);
        lastFailureAtNanos = nanoClock.getAsLong();
    }

    void recordLoadedCopy(LoadReason reason) {
        scheduleNextRefresh();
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

    private static Duration lengthenRetryDelay(Duration retryDelay) {
        Duration nextDelay = retryDelay.isZero() ? SHORTEST_LOAD_RETRY_DELAY : retryDelay.multipliedBy(2);
        boolean nextDelayIsTooLong = nextDelay.compareTo(LONGEST_LOAD_RETRY_DELAY) > 0;
        return nextDelayIsTooLong ? LONGEST_LOAD_RETRY_DELAY : nextDelay;
    }
}
