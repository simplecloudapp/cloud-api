package app.simplecloud.api.internal.networkcopy;

import build.buf.gen.simplecloud.controller.v2.StateCopyMode;

/**
 * What a read needs to know of the last pulse the synchronizer handled.
 *
 * @param interruptionCountAtStart the NATS interruptions counted when its handling began
 * @param connectedAtEnd           whether the NATS connection was CONNECTED when its handling ended
 */
record HandledPulse(long handledAtNanos, long interruptionCountAtStart, boolean connectedAtEnd, StateCopyMode copyMode) {
}
