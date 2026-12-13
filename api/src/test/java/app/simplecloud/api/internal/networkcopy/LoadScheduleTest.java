package app.simplecloud.api.internal.networkcopy;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.time.Duration;
import java.util.concurrent.atomic.AtomicLong;
import java.util.random.RandomGenerator;

import static org.junit.jupiter.api.Assertions.assertEquals;

class LoadScheduleTest {

    // Draws the shortest refresh interval, 25 minutes.
    private static final RandomGenerator LOWEST_RANDOM = new RandomGenerator() {
        @Override
        public long nextLong() {
            throw new UnsupportedOperationException();
        }

        @Override
        public long nextLong(long origin, long bound) {
            return origin;
        }
    };

    @ParameterizedTest(name = "{0}")
    @CsvSource(delimiter = '|', textBlock = """
            new schedule                                  |                                  | false | true
            loaded copy, just before its interval         | load +25m -1ns                   | false | false
            loaded copy, at its interval                  | load +25m                        | false | true
            failed load, just before 5 seconds            | fail +5s -1ns                    | true  | true
            failed load, at 5 seconds                     | fail +5s                         | false | true
            second failure doubles the delay              | fail +5s fail +10s -1ns          | true  | true
            second failure, at 10 seconds                 | fail +5s fail +10s               | false | true
            delay stops at 5 minutes                      | fail fail fail fail fail fail fail +5m -1ns | true | true
            delay of 5 minutes ends                       | fail fail fail fail fail fail fail +5m | false | true
            loaded copy ends the retry delay              | fail load                        | false | false
            reloaded copy keeps the retry delay           | fail reload                      | true  | false
            accepted reloaded copy ends the retry delay   | fail reload accept               | false | false
            loaded copy dropped at once is no failure     | load drop                        | false | false
            reloaded copy dropped before acceptance       | reload drop +5s -1ns             | true  | false
            second such drop doubles the delay            | reload drop +5s reload drop +10s -1ns | true | false
            reloaded copy dropped after acceptance        | reload accept drop               | false | false
            later accepting pulse keeps a later failure   | reload accept fail accept        | true  | false
            failed load does not delay the refresh        | load +25m fail                   | true  | true
            failed refresh starts a normal interval        | load +25m reschedule +25m -1ns    | false | false
            next refresh after a failure                   | load +25m reschedule +25m         | false | true
            """)
    void answersAfterSteps(String caseName, String steps, boolean waitingToRetry, boolean refreshDue) {
        AtomicLong nanoTime = new AtomicLong(Duration.ofHours(1).toNanos());
        LoadSchedule loadSchedule = new LoadSchedule(nanoTime::get, LOWEST_RANDOM);

        for (String step : steps == null ? new String[0] : steps.trim().split("\\s+")) {
            switch (step) {
                case "load" -> loadSchedule.recordLoadedCopy(LoadReason.START);
                case "reload" -> loadSchedule.recordLoadedCopy(LoadReason.GAP);
                case "fail" -> loadSchedule.recordFailedLoad();
                case "reschedule" -> loadSchedule.scheduleNextRefresh();
                case "accept" -> loadSchedule.recordAcceptedCopy();
                case "drop" -> loadSchedule.recordDroppedCopy(LoadReason.GAP);
                case "+5s" -> nanoTime.addAndGet(Duration.ofSeconds(5).toNanos());
                case "+10s" -> nanoTime.addAndGet(Duration.ofSeconds(10).toNanos());
                case "+5m" -> nanoTime.addAndGet(Duration.ofMinutes(5).toNanos());
                case "+25m" -> nanoTime.addAndGet(Duration.ofMinutes(25).toNanos());
                case "-1ns" -> nanoTime.decrementAndGet();
                default -> throw new IllegalArgumentException("unknown step " + step);
            }
        }

        assertEquals(waitingToRetry, loadSchedule.isWaitingToRetry(), "waiting to retry");
        assertEquals(refreshDue, loadSchedule.isRefreshDue(), "refresh due");
    }
}
