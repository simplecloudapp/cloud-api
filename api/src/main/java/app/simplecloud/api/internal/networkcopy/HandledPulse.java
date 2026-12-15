package app.simplecloud.api.internal.networkcopy;

import build.buf.gen.simplecloud.controller.v2.StateCopyMode;

import java.time.Duration;

record HandledPulse(long handledAtNanos, long interruptionCountAtStart, boolean connectedAtStartAndEnd, StateCopyMode copyMode) {
    private static final Duration PULSE_SILENCE_LIMIT = Duration.ofSeconds(15);

    boolean allowsAnswersAt(long nowNanos) {
        return copyMode == StateCopyMode.STATE_COPY_MODE_ANSWER
                && connectedAtStartAndEnd
                && nowNanos - handledAtNanos <= PULSE_SILENCE_LIMIT.toNanos();
    }
}
