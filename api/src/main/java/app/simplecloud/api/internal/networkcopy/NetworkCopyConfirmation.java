package app.simplecloud.api.internal.networkcopy;

import app.simplecloud.api.internal.nats.NatsSession;
import build.buf.gen.simplecloud.controller.v2.StateCopyMode;
import org.jetbrains.annotations.Nullable;

import java.time.Duration;

/** The controller's last word that the copy is right, and whether it may answer reads. */
record NetworkCopyConfirmation(@Nullable NatsSession session, StateCopyMode mode, long confirmedAtNanos) {

    // Three pulses. If all of them are missing, the controller or the broker may be gone.
    private static final Duration VALID_FOR = Duration.ofSeconds(15);

    /** Changes that were sent between two NATS sessions are lost, so a confirmation counts only for its own. */
    boolean allowsReads(@Nullable NatsSession currentSession, long nowNanos) {
        if (mode != StateCopyMode.STATE_COPY_MODE_ANSWER) {
            return false;
        }
        if (session == null || !session.equals(currentSession)) {
            return false;
        }
        return nowNanos - confirmedAtNanos <= VALID_FOR.toNanos();
    }
}
