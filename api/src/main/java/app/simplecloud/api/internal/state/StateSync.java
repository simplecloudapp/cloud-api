package app.simplecloud.api.internal.state;

import build.buf.gen.simplecloud.controller.v2.StateBatch;
import build.buf.gen.simplecloud.controller.v2.StateCopyMode;
import build.buf.gen.simplecloud.controller.v2.StatePulse;

import java.time.Duration;
import java.util.concurrent.ThreadLocalRandom;

import static build.buf.gen.simplecloud.controller.v2.StateCopyMode.*;

// One dispatcher processes pulses, snapshot loads and batches in order. Writes, events and plugin
// reads run concurrently. Never hold this lock while loading a snapshot or running a query.
final class StateSync {
    private static final long PULSE_TIMEOUT = Duration.ofSeconds(15).toNanos();
    private static final long CHECKSUM_WINDOW = Duration.ofMinutes(10).toNanos();

    private StateCopyMode mode = STATE_COPY_MODE_OFF;
    private NetworkCopy copy;
    private long history;
    private long requiredRevision;
    private long lastPulse;
    private long interruptions;
    private long refreshAt;
    private Long lastChecksumLoad;
    private boolean repeatedMismatch;
    private String reason = "start";
    private StatePulse loading;

    synchronized boolean enabled() {
        return mode != STATE_COPY_MODE_OFF;
    }

    synchronized NetworkCopy readable(long now, long interruptionCount) {
        if (mode != STATE_COPY_MODE_ANSWER || copy == null || copy.revision() < requiredRevision) return null;
        if (interrupted(now, interruptionCount)) return null;
        if (repeatedMismatch && now - lastChecksumLoad < CHECKSUM_WINDOW) return null;
        return copy;
    }

    private boolean interrupted(long now, long interruptionCount) {
        return now - lastPulse >= PULSE_TIMEOUT || interruptions != interruptionCount;
    }

    static boolean keepsCopy(StatePulse pulse) {
        return pulse.getCopyMode() == STATE_COPY_MODE_SYNC || pulse.getCopyMode() == STATE_COPY_MODE_ANSWER;
    }

    // Only a pulse can enable a copy. A non-null result asks the dispatcher to load it over HTTP.
    synchronized String pulse(StatePulse pulse, long now, long interruptionCount) {
        if (!keepsCopy(pulse)) {
            mode = STATE_COPY_MODE_OFF;
            invalidate("start");
            requiredRevision = 0;
            return null;
        }
        if (enabled() && pulse.getHistoryId() != history) {
            invalidate("history");
            requiredRevision = 0;
        } else if (copy != null && interrupted(now, interruptionCount)) {
            invalidate("interruption");
        }
        mode = pulse.getCopyMode();
        lastPulse = now;
        interruptions = interruptionCount;
        history = pulse.getHistoryId();
        if (copy != null) checkCopy(pulse, now);
        if (copy != null) return null;
        if (reason.equals("checksum")) {
            repeatedMismatch = lastChecksumLoad != null && now - lastChecksumLoad < CHECKSUM_WINDOW;
            lastChecksumLoad = now;
        }
        loading = pulse;
        return reason;
    }

    private void checkCopy(StatePulse pulse, long now) {
        if (pulse.getRevision() > copy.revision()) {
            invalidate("gap");
        } else if (mismatch(pulse, copy)) {
            invalidate("checksum");
        } else if (now - refreshAt >= 0) {
            invalidate("refresh");
        } else if (pulse.getRevision() == copy.revision()) {
            copy = copy.withMetrics(pulse.getMetricsList());
        }
    }

    synchronized void loaded(StatePulse pulse, NetworkCopy snapshot) {
        // A write with no revision can invalidate the load while its HTTP request is in flight.
        if (loading != pulse) return;
        loading = null;
        if (snapshot.history() != history) {
            invalidate("history");
        } else if (snapshot.revision() < pulse.getRevision()) {
            invalidate("gap");
        } else if (mismatch(pulse, snapshot)) {
            invalidate("checksum");
        } else {
            copy = snapshot;
            long seconds = ThreadLocalRandom.current().nextLong(25 * 60, 35 * 60 + 1);
            refreshAt = lastPulse + Duration.ofSeconds(seconds).toNanos();
        }
    }

    private boolean mismatch(StatePulse pulse, NetworkCopy data) {
        return pulse.hasChecksum() && pulse.getRevision() == data.revision() && pulse.getChecksum() != data.checksum();
    }

    synchronized void batch(StateBatch batch) {
        if (copy == null) return;
        if (batch.getHistoryId() != history) {
            invalidate("history");
        } else if (batch.getRevision() <= copy.revision()) {
            return;
        } else if (batch.getBaseRevision() > copy.revision()) {
            invalidate("gap");
        } else {
            // A snapshot can land inside the range. Each row carries its final value.
            copy = copy.apply(batch);
        }
    }

    synchronized void observe(String historyHeader, String revisionHeader) {
        if (!enabled()) return;
        if (historyHeader == null || revisionHeader == null) {
            invalidate("no-revision");
            return;
        }
        try {
            long observedHistory = Long.parseUnsignedLong(historyHeader);
            long revision = Long.parseLong(revisionHeader);
            if (revision < 0) {
                invalidate("no-revision");
            } else if (observedHistory != history) {
                invalidate("history");
            } else {
                requiredRevision = Math.max(requiredRevision, revision);
            }
        } catch (NumberFormatException ignored) {
            invalidate("no-revision");
        }
    }

    synchronized void invalidate(String reason) {
        this.reason = reason;
        copy = null;
        loading = null;
    }
}
