package app.simplecloud.api.internal.networkcopy;

import java.time.Duration;

interface Clock {
    long nanoTime();

    void sleep(Duration duration) throws InterruptedException;
}
