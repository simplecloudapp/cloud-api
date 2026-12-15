package app.simplecloud.api.internal.state;

import build.buf.gen.simplecloud.controller.v2.*;
import org.junit.jupiter.api.Test;

import java.time.Duration;

import static build.buf.gen.simplecloud.controller.v2.StateCopyMode.*;
import static org.junit.jupiter.api.Assertions.*;

class StateSyncTest {
    private static final long SECOND = Duration.ofSeconds(1).toNanos();
    private final StateSync sync = new StateSync();
    private final StatePulse answer = StatePulse.newBuilder().setHistoryId(-1).setRevision(5).setChecksum(0)
            .setCopyMode(STATE_COPY_MODE_ANSWER).build();
    private final NetworkCopy snapshot = NetworkCopy.from(NetworkState.newBuilder().setHistoryId(-1).setRevision(5).build());

    @Test
    void onlyAnswerModeServesTheCopyAndOffDiscardsIt() {
        var shadow = answer.toBuilder().setCopyMode(STATE_COPY_MODE_SYNC).build();
        assertEquals("start", sync.pulse(shadow, 0, 0));
        sync.loaded(shadow, snapshot);
        assertNull(sync.readable(0, 0));
        assertNull(sync.pulse(answer, SECOND, 0));
        assertNotNull(sync.readable(SECOND, 0));
        assertNull(sync.pulse(StatePulse.getDefaultInstance(), 2 * SECOND, 0));
        assertFalse(sync.enabled());
        assertNull(sync.readable(2 * SECOND, 0));
        assertEquals("start", sync.pulse(answer, 3 * SECOND, 0));
    }

    @Test
    void newHistoryGapsAndMissedPulsesRequireReloads() {
        start();
        assertNull(sync.readable(15 * SECOND, 0));
        assertEquals("interruption", sync.pulse(answer, 16 * SECOND, 0));
        sync.loaded(answer, snapshot);
        assertNull(sync.readable(17 * SECOND, 1));
        assertEquals("interruption", sync.pulse(answer, 17 * SECOND, 1));
        sync.loaded(answer, snapshot);
        var gap = StateBatch.newBuilder().setHistoryId(-1).setBaseRevision(7).setRevision(7).build();
        sync.batch(gap);
        assertNull(sync.readable(17 * SECOND, 1));
        var later = answer.toBuilder().setRevision(7).build();
        assertEquals("gap", sync.pulse(later, 18 * SECOND, 1));
        sync.loaded(later, snapshot);
        assertNull(sync.readable(18 * SECOND, 1));
        var restored = answer.toBuilder().setHistoryId(3).setRevision(1).build();
        assertEquals("history", sync.pulse(restored, 19 * SECOND, 1));
        sync.loaded(restored, snapshot);
        assertNull(sync.readable(19 * SECOND, 1));
    }

    @Test
    void anOlderEventDoesNotLowerTheRequiredWriteRevision() {
        start();
        sync.observe("18446744073709551615", "8");
        sync.observe("18446744073709551615", "6");
        sync.batch(StateBatch.newBuilder().setHistoryId(-1).setBaseRevision(4).setRevision(7).build());
        assertNull(sync.readable(0, 0));
        sync.batch(StateBatch.newBuilder().setHistoryId(-1).setBaseRevision(7).setRevision(8).build());
        assertEquals(8, sync.readable(0, 0).revision());
    }

    @Test
    void writeWithoutRevisionDiscardsEvenALoadAlreadyUnderway() {
        start();
        sync.observe(null, null);
        assertNull(sync.readable(0, 0));
        assertEquals("no-revision", sync.pulse(answer, SECOND, 0));
        sync.observe("bad", "9");
        sync.loaded(answer, snapshot);
        assertNull(sync.readable(SECOND, 0));
    }

    @Test
    void repeatedChecksumFailuresKeepReadsOnHttpForTenMinutes() {
        start();
        var wrong = answer.toBuilder().setChecksum(1).build();
        assertEquals("checksum", sync.pulse(wrong, SECOND, 0));
        sync.loaded(wrong, snapshot);
        assertNull(sync.readable(SECOND, 0));
        assertEquals("checksum", sync.pulse(answer, 2 * SECOND, 0));
        sync.loaded(answer, snapshot);
        assertNull(sync.readable(2 * SECOND, 0));
        for (int time = 7; time < 602; time += 5) {
            assertNull(sync.pulse(answer, time * SECOND, 0));
        }
        assertNull(sync.readable(601 * SECOND, 0));
        assertNull(sync.pulse(answer, 602 * SECOND, 0));
        assertNotNull(sync.readable(602 * SECOND, 0));
    }

    @Test
    void healthyCopiesRefreshBetweenTwentyFiveAndThirtyFiveMinutes() {
        start();
        for (int time = 5; time <= 35 * 60; time += 5) {
            String reason = sync.pulse(answer, time * SECOND, 0);
            if (reason != null) {
                assertTrue(time >= 25 * 60);
                assertEquals("refresh", reason);
                return;
            }
        }
        fail("No refresh requested");
    }

    private void start() {
        assertEquals("start", sync.pulse(answer, 0, 0));
        sync.loaded(answer, snapshot);
        assertNotNull(sync.readable(0, 0));
    }
}
