package app.simplecloud.api.internal.networkcopy;

import java.io.InterruptedIOException;
import java.time.Duration;
import java.util.random.RandomGenerator;

final class LoadSchedule {
    static final Duration SHORTEST_REFRESH_INTERVAL = Duration.ofMinutes(25);
    static final Duration LONGEST_REFRESH_INTERVAL = Duration.ofMinutes(35);
    static final Duration SHORTEST_LOAD_RETRY_DELAY = Duration.ofSeconds(5);
    static final Duration LONGEST_LOAD_RETRY_DELAY = Duration.ofSeconds(30);

    private static final Duration LONGEST_LOAD_PAUSE = Duration.ofSeconds(3);

    private final Clock clock;
    private final RandomGenerator random;
    private long nextRefreshAtNanos;
    private Duration loadRetryDelay = Duration.ZERO;
    private long lastFailureAtNanos;
    private boolean awaitingConfirmation;
    private boolean requestedSnapshot;

    LoadSchedule(Clock clock, RandomGenerator random) {
        this.clock = clock;
        this.random = random;
    }

    void pauseBeforeReload(LoadReason reason) throws InterruptedIOException {
        if (!requestedSnapshot) {
            requestedSnapshot = true;
            return;
        }
        // Clients can lose their copies together. Periodic refreshes are already spread out.
        if (reason == LoadReason.REFRESH) {
            return;
        }
        Duration pause = Duration.ofNanos(random.nextLong(LONGEST_LOAD_PAUSE.toNanos()));
        try {
            clock.sleep(pause);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new InterruptedIOException("the pause before the network state load was interrupted");
        }
    }

    boolean isWaitingToRetry() {
        return !loadRetryDelay.isZero() && clock.nanoTime() - lastFailureAtNanos < loadRetryDelay.toNanos();
    }

    boolean isRefreshDue() {
        return clock.nanoTime() - nextRefreshAtNanos >= 0;
    }

    void scheduleNextRefresh() {
        long interval = random.nextLong(SHORTEST_REFRESH_INTERVAL.toNanos(), LONGEST_REFRESH_INTERVAL.toNanos());
        nextRefreshAtNanos = clock.nanoTime() + interval;
    }

    void recordFailedLoad() {
        loadRetryDelay = lengthenRetryDelay(loadRetryDelay);
        lastFailureAtNanos = clock.nanoTime();
    }

    void recordLoadedCopy(LoadReason reason) {
        requestedSnapshot = true;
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
        if (!awaitingConfirmation) {
            return;
        }
        // If a replacement also disagrees with the relay, retrying on every pulse would overload the Controller.
        boolean copyContradictsRelay = switch (reason) {
            case HISTORY, GAP, CHECKSUM, UNREADABLE -> true;
            case START, INTERRUPTION, REFRESH, NO_REVISION -> false;
        };
        if (copyContradictsRelay) {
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
