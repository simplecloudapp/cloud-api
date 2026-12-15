package app.simplecloud.api.internal.networkcopy;

import java.time.Duration;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicLong;

final class TestClock implements Clock {
    private final AtomicLong now = new AtomicLong();
    final List<Duration> pauses = new CopyOnWriteArrayList<>();
    volatile boolean interruptSleep;

    @Override
    public long nanoTime() {
        return now.get();
    }

    void advance(Duration duration) {
        now.addAndGet(duration.toNanos());
    }

    @Override
    public void sleep(Duration duration) throws InterruptedException {
        pauses.add(duration);
        if (interruptSleep) {
            throw new InterruptedException();
        }
    }
}
