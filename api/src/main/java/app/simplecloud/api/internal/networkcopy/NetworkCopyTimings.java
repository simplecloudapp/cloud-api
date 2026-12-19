package app.simplecloud.api.internal.networkcopy;

import java.time.Duration;
import java.util.List;

/**
 * The waits and intervals of the network copy. The standard values follow the Controller's protocol; tests use
 * shorter ones.
 *
 * @param startupWait          how long the first reads wait for the first snapshot
 * @param changeWait           how long a write or event waits until the copy shows its change
 * @param confirmationLifetime how long a pulse or a fresh snapshot lets the copy answer
 * @param maxLoadDelay         the longest random delay before a load, so that clients spread their requests
 * @param loadBackoff          the pause after the first, second, third and every later load that no pulse confirmed
 * @param minRefreshInterval   the shortest time after a load before the periodic reload
 * @param maxRefreshInterval   the longest time after a load before the periodic reload
 * @param checksumQuietPeriod  the period in which a second checksum fault keeps reads on HTTP
 */
record NetworkCopyTimings(
        Duration startupWait,
        Duration changeWait,
        Duration confirmationLifetime,
        Duration maxLoadDelay,
        List<Duration> loadBackoff,
        Duration minRefreshInterval,
        Duration maxRefreshInterval,
        Duration checksumQuietPeriod
) {

    static final NetworkCopyTimings STANDARD = new NetworkCopyTimings(
            Duration.ofSeconds(3),
            Duration.ofSeconds(3),
            Duration.ofSeconds(15),
            Duration.ofSeconds(3),
            List.of(Duration.ofSeconds(5), Duration.ofSeconds(10), Duration.ofSeconds(20), Duration.ofSeconds(30)),
            Duration.ofMinutes(25),
            Duration.ofMinutes(35),
            Duration.ofMinutes(10)
    );
}
