package app.simplecloud.api.internal.networkcopy;

import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;

/**
 * Formats the Controller's timestamps as its HTTP API does: RFC 3339 in UTC with only as many fraction digits as
 * needed, like Go's {@code time.RFC3339Nano}.
 */
final class StateTimestamps {

    private static final DateTimeFormatter UP_TO_SECONDS =
            DateTimeFormatter.ofPattern("uuuu-MM-dd'T'HH:mm:ss").withZone(ZoneOffset.UTC);

    private StateTimestamps() {
    }

    static String formatMicros(long epochMicros) {
        long seconds = Math.floorDiv(epochMicros, 1_000_000L);
        long nanos = Math.floorMod(epochMicros, 1_000_000L) * 1_000L;
        return format(Instant.ofEpochSecond(seconds, nanos));
    }

    static String formatNanos(long epochNanos) {
        long seconds = Math.floorDiv(epochNanos, 1_000_000_000L);
        long nanos = Math.floorMod(epochNanos, 1_000_000_000L);
        return format(Instant.ofEpochSecond(seconds, nanos));
    }

    private static String format(Instant instant) {
        StringBuilder text = new StringBuilder(UP_TO_SECONDS.format(instant));
        if (instant.getNano() != 0) {
            String fraction = String.format("%09d", instant.getNano());
            text.append('.').append(fraction.replaceFirst("0+$", ""));
        }
        return text.append('Z').toString();
    }
}
