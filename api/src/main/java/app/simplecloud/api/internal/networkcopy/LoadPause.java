package app.simplecloud.api.internal.networkcopy;

import java.time.Duration;

/**
 * The wait before a snapshot load. Injected, so tests do not sleep.
 */
@FunctionalInterface
interface LoadPause {
    void pauseFor(Duration duration) throws InterruptedException;
}
