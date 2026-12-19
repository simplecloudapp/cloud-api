package app.simplecloud.api.internal.networkcopy;

import org.junit.jupiter.api.Test;

import java.time.Duration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LoadScheduleTest {

    @Test
    void onlyTheFirstLoadStartsWithoutARandomDelayOfUpToThreeSeconds() {
        LoadSchedule schedule = new LoadSchedule(NetworkCopyTimings.STANDARD);
        schedule.request(LoadReason.START);

        assertEquals(Duration.ZERO, schedule.startLoad().delay());

        Duration longestDelay = Duration.ZERO;
        for (int i = 0; i < 200; i++) {
            schedule.request(LoadReason.GAP);
            Duration delay = schedule.startLoad().delay();
            assertTrue(delay.compareTo(Duration.ofSeconds(3)) <= 0, "delay " + delay);
            longestDelay = delay.compareTo(longestDelay) > 0 ? delay : longestDelay;
        }
        assertTrue(longestDelay.compareTo(Duration.ofSeconds(1)) > 0, "longest delay " + longestDelay);
    }

    @Test
    void keepsTheFirstReasonWhileALoadIsRequested() {
        LoadSchedule schedule = new LoadSchedule(NetworkCopyTimings.STANDARD);

        schedule.request(LoadReason.GAP);
        schedule.request(LoadReason.HISTORY);

        assertEquals(LoadReason.GAP, schedule.startLoad().reason());
    }
}
