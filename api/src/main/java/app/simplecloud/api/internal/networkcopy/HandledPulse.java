package app.simplecloud.api.internal.networkcopy;

import build.buf.gen.simplecloud.controller.v2.StateCopyMode;

/**
 * What a read needs to know of the last pulse the synchronizer handled.
 *
 * @param interruptionCountAtStart the NATS interruptions counted when its handling began
 * @param connectedAtStartAndEnd   whether the NATS connection was CONNECTED both when its handling began and when it
 *                                 ended
 */
record HandledPulse(long handledAtNanos, long interruptionCountAtStart, boolean connectedAtStartAndEnd, StateCopyMode copyMode) {
}
