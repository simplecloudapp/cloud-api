package app.simplecloud.api.internal.networkcopy;

import java.time.Duration;

@FunctionalInterface
interface LoadPause {
    void pauseFor(Duration duration) throws InterruptedException;
}
