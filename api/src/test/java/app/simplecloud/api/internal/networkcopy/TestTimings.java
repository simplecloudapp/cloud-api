package app.simplecloud.api.internal.networkcopy;

import java.time.Duration;
import java.util.List;

/**
 * Timings for tests. Loads start without random delay or backoff, and a healthy copy is not reloaded. The waits are
 * long enough that only a test that shortens them sees one end.
 */
final class TestTimings {

    private Duration startupWait = Duration.ofSeconds(5);
    private Duration changeWait = Duration.ofSeconds(5);
    private Duration confirmationLifetime = Duration.ofSeconds(15);
    private List<Duration> loadBackoff = List.of(Duration.ZERO);
    private Duration refreshInterval = Duration.ofHours(1);
    private Duration checksumQuietPeriod = Duration.ofMinutes(10);

    TestTimings startupWait(Duration startupWait) {
        this.startupWait = startupWait;
        return this;
    }

    TestTimings changeWait(Duration changeWait) {
        this.changeWait = changeWait;
        return this;
    }

    TestTimings confirmationLifetime(Duration confirmationLifetime) {
        this.confirmationLifetime = confirmationLifetime;
        return this;
    }

    TestTimings loadBackoff(Duration... loadBackoff) {
        this.loadBackoff = List.of(loadBackoff);
        return this;
    }

    TestTimings refreshInterval(Duration refreshInterval) {
        this.refreshInterval = refreshInterval;
        return this;
    }

    TestTimings checksumQuietPeriod(Duration checksumQuietPeriod) {
        this.checksumQuietPeriod = checksumQuietPeriod;
        return this;
    }

    NetworkCopyTimings build() {
        return new NetworkCopyTimings(
                startupWait,
                changeWait,
                confirmationLifetime,
                Duration.ZERO,
                loadBackoff,
                refreshInterval,
                refreshInterval,
                checksumQuietPeriod
        );
    }
}
