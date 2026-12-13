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

    // Steps: load, reload (after a drop), fail, failrefresh, checksum, accept and drop record; +5s, +10m and -1ns move the clock.
    @ParameterizedTest(name = "{0}")
    @CsvSource(delimiter = '|', textBlock = """
            new schedule                                  |                                  | false | true  | true
            loaded copy, just before its interval         | load +25m -1ns                   | false | false | true
            loaded copy, at its interval                  | load +25m                        | false | true  | true
            failed load, just before 5 seconds            | fail +5s -1ns                    | true  | true  | true
            failed load, at 5 seconds                     | fail +5s                         | false | true  | true
            second failure doubles the delay              | fail +5s fail +10s -1ns          | true  | true  | true
            second failure, at 10 seconds                 | fail +5s fail +10s               | false | true  | true
            delay stops at 5 minutes                      | fail fail fail fail fail fail fail +5m -1ns | true | true | true
            delay of 5 minutes ends                       | fail fail fail fail fail fail fail +5m | false | true | true
            loaded copy ends the retry delay              | fail load                        | false | false | true
            reloaded copy keeps the retry delay           | fail reload                      | true  | false | true
            accepted reloaded copy ends the retry delay   | fail reload accept               | false | false | true
            loaded copy dropped at once is no failure     | load drop                        | false | false | true
            reloaded copy dropped before acceptance       | reload drop +5s -1ns             | true  | false | true
            second such drop doubles the delay            | reload drop +5s reload drop +10s -1ns | true | false | true
            reloaded copy dropped after acceptance        | reload accept drop               | false | false | true
            later accepting pulse keeps a later failure   | reload accept fail accept        | true  | false | true
            failed load does not delay the refresh        | load +25m fail                   | true  | true  | true
            failed refresh, just before 5 seconds         | load +25m failrefresh +5s -1ns   | false | false | true
            failed refresh, at 5 seconds                  | load +25m failrefresh +5s        | false | true  | true
            second failed refresh doubles the delay       | load +25m failrefresh +5s failrefresh +10s -1ns | false | false | true
            failed refresh does not delay other loads     | load +25m failrefresh            | false | false | true
            loaded copy ends the refresh delay            | load +25m failrefresh load +25m  | false | true  | true
            checksum load, just before 10 minutes         | checksum +10m -1ns               | false | true  | false
            checksum load, at 10 minutes                  | checksum +10m                    | false | true  | true
            """)
    void answersAfterSteps(String caseName, String steps, boolean waitingToRetry, boolean refreshDue, boolean checksumLoadAllowed) {
        AtomicLong nanoTime = new AtomicLong(Duration.ofHours(1).toNanos());
        LoadSchedule loadSchedule = new LoadSchedule(nanoTime::get, LOWEST_RANDOM);

        for (String step : steps == null ? new String[0] : steps.trim().split("\\s+")) {
            switch (step) {
                case "load" -> loadSchedule.recordLoadedCopy(LoadReason.START);
                case "reload" -> loadSchedule.recordLoadedCopy(LoadReason.GAP);
                case "fail" -> loadSchedule.recordFailedLoad();
                case "failrefresh" -> loadSchedule.recordFailedRefresh();
                case "checksum" -> loadSchedule.recordChecksumLoad();
                case "accept" -> loadSchedule.recordAcceptedCopy();
                case "drop" -> loadSchedule.recordDroppedCopy(LoadReason.GAP);
                case "+5s" -> nanoTime.addAndGet(Duration.ofSeconds(5).toNanos());
                case "+10s" -> nanoTime.addAndGet(Duration.ofSeconds(10).toNanos());
                case "+5m" -> nanoTime.addAndGet(Duration.ofMinutes(5).toNanos());
                case "+10m" -> nanoTime.addAndGet(Duration.ofMinutes(10).toNanos());
                case "+25m" -> nanoTime.addAndGet(Duration.ofMinutes(25).toNanos());
                case "-1ns" -> nanoTime.decrementAndGet();
                default -> throw new IllegalArgumentException("unknown step " + step);
            }
        }

        assertEquals(waitingToRetry, !loadSchedule.canLoad(LoadReason.START), "waiting to retry");
        assertEquals(refreshDue, loadSchedule.isRefreshDue(), "refresh due");
        assertEquals(checksumLoadAllowed, loadSchedule.isChecksumLoadAllowed(), "checksum load allowed");
    }
}
