package app.simplecloud.api.internal.networkcopy;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.time.Duration;
import java.util.random.RandomGenerator;

import static org.junit.jupiter.api.Assertions.assertEquals;

class SnapshotLoadPolicyTest {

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
            new policy                                    |                                  | false | true
            loaded copy, just before its interval         | load +25m -1ns                   | false | false
            loaded copy, at its interval                  | load +25m                        | false | true
            failed load, just before 5 seconds            | fail +5s -1ns                    | true  | true
            failed load, at 5 seconds                     | fail +5s                         | false | true
            second failure doubles the delay              | fail +5s fail +10s -1ns          | true  | true
            second failure, at 10 seconds                 | fail +5s fail +10s               | false | true
            fourth failure waits 30 seconds               | fail fail fail fail +30s -1ns    | true  | true
            fifth failure still waits only 30 seconds     | fail fail fail fail fail +30s    | false | true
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
    void determinesWhenToRetryAndRefresh(String caseName, String steps, boolean waitingToRetry, boolean refreshDue) {
        TestClock clock = new TestClock();
        clock.advance(Duration.ofHours(1));
        SnapshotLoadPolicy loadPolicy = new SnapshotLoadPolicy(clock, LOWEST_RANDOM);

        for (String step : steps == null ? new String[0] : steps.trim().split("\\s+")) {
            switch (step) {
                case "load" -> loadPolicy.recordSnapshotLoaded(LoadReason.START);
                case "reload" -> loadPolicy.recordSnapshotLoaded(LoadReason.GAP);
                case "fail" -> loadPolicy.increaseRetryDelay();
                case "reschedule" -> loadPolicy.scheduleNextRefresh();
                case "accept" -> loadPolicy.recordCopyAcceptedByPulse();
                case "drop" -> loadPolicy.recordCopyDiscarded(LoadReason.GAP);
                case "+5s" -> clock.advance(Duration.ofSeconds(5));
                case "+10s" -> clock.advance(Duration.ofSeconds(10));
                case "+30s" -> clock.advance(Duration.ofSeconds(30));
                case "+25m" -> clock.advance(Duration.ofMinutes(25));
                case "-1ns" -> clock.advance(Duration.ofNanos(-1));
                default -> throw new IllegalArgumentException("unknown step " + step);
            }
        }

        assertEquals(waitingToRetry, loadPolicy.isWaitingToRetry(), "waiting to retry");
        assertEquals(refreshDue, loadPolicy.isRefreshDue(), "refresh due");
    }
}
