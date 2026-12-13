package app.simplecloud.api.internal.networkcopy;

import java.time.Duration;

class NetworkCopyClock {
    long nanoTime() {
        return System.nanoTime();
    }

    void sleep(Duration duration) throws InterruptedException {
        Thread.sleep(duration);
    }
}
