package app.simplecloud.api.internal.networkcopy;

import java.io.InterruptedIOException;
import java.time.Duration;
import java.util.Random;
import java.util.random.RandomGenerator;

final class SnapshotLoadPolicy {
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
    private boolean awaitingPulseAfterReload;
    private boolean hasRequestedSnapshot;

    SnapshotLoadPolicy() {
        this(new SystemClock(), new Random());
    }

    SnapshotLoadPolicy(Clock clock, RandomGenerator random) {
        this.clock = clock;
        this.random = random;
    }

    void pauseBeforeLoad(LoadReason reason) throws InterruptedIOException {
        if (!hasRequestedSnapshot) {
            hasRequestedSnapshot = true;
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

    void increaseRetryDelay() {
        loadRetryDelay = nextRetryDelay(loadRetryDelay);
        lastFailureAtNanos = clock.nanoTime();
    }

    void recordSnapshotLoaded(LoadReason reason) {
        scheduleNextRefresh();
        awaitingPulseAfterReload = reason != LoadReason.START && reason != LoadReason.REFRESH;
        if (!awaitingPulseAfterReload) {
            loadRetryDelay = Duration.ZERO;
        }
    }

    void recordCopyAcceptedByPulse() {
        if (awaitingPulseAfterReload) {
            loadRetryDelay = Duration.ZERO;
            awaitingPulseAfterReload = false;
        }
    }

    void recordCopyDiscarded(LoadReason reason) {
        if (!awaitingPulseAfterReload) {
            return;
        }
        // If a replacement also disagrees with the relay, retrying on every pulse would overload the Controller.
        boolean copyContradictsRelay = switch (reason) {
            case HISTORY, GAP, CHECKSUM, UNREADABLE -> true;
            case START, INTERRUPTION, REFRESH, WRITE_WITHOUT_REVISION -> false;
        };
        if (copyContradictsRelay) {
            increaseRetryDelay();
            awaitingPulseAfterReload = false;
        }
    }

    private static Duration nextRetryDelay(Duration retryDelay) {
        Duration nextDelay = retryDelay.isZero() ? SHORTEST_LOAD_RETRY_DELAY : retryDelay.multipliedBy(2);
        if (nextDelay.compareTo(LONGEST_LOAD_RETRY_DELAY) > 0) {
            return LONGEST_LOAD_RETRY_DELAY;
        }
        return nextDelay;
    }
}
