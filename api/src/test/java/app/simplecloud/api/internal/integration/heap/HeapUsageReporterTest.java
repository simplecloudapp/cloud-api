package app.simplecloud.api.internal.integration.heap;

import app.simplecloud.api.internal.nats.FakeNatsClient;
import io.nats.client.Message;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.*;

@Timeout(5)
class HeapUsageReporterTest {

    private static final String NETWORK_ID = "test-network";
    private static final String SERVER_ID = "11111111-1111-1111-1111-111111111111";
    private static final int TICK_AT_ONE_MINUTE = 12;
    private static final int TICK_AT_NINETY_SECONDS = 18;
    private static final int TICK_AT_TWO_MINUTES = 24;

    @Test
    void reportIsDueOnEveryTickOfTheFirstMinute() {
        for (int tick = 0; tick <= TICK_AT_ONE_MINUTE; tick++) {
            assertTrue(HeapUsageReporter.isReportDue(tick), "tick " + tick);
        }
    }

    @Test
    void reportIsDueEveryThirtySecondsAfterTheFirstMinute() {
        for (int tick = TICK_AT_ONE_MINUTE + 1; tick < TICK_AT_NINETY_SECONDS; tick++) {
            assertFalse(HeapUsageReporter.isReportDue(tick), "tick " + tick);
        }
        assertTrue(HeapUsageReporter.isReportDue(TICK_AT_NINETY_SECONDS));
        for (int tick = TICK_AT_NINETY_SECONDS + 1; tick < TICK_AT_TWO_MINUTES; tick++) {
            assertFalse(HeapUsageReporter.isReportDue(tick), "tick " + tick);
        }
        assertTrue(HeapUsageReporter.isReportDue(TICK_AT_TWO_MINUTES));
    }

    @Test
    void publishesUsedHeapAsDecimalNumberOnTheServerSubject() {
        FakeNatsClient natsClient = FakeNatsClient.withoutRequests();
        HeapUsageReporter reporter = new HeapUsageReporter(natsClient, NETWORK_ID, SERVER_ID);

        reporter.reportIfDue();

        Message report = natsClient.published().getFirst();
        assertEquals(NETWORK_ID + ".server." + SERVER_ID + ".heap-usage", report.getSubject());
        String heapUsedBytesText = new String(report.getData(), StandardCharsets.US_ASCII);
        assertTrue(Long.parseLong(heapUsedBytesText) > 0);
    }

    @Test
    void startPublishesNothingWithoutServerId() throws InterruptedException {
        FakeNatsClient natsClient = FakeNatsClient.withoutRequests();
        HeapUsageReporter reporter = new HeapUsageReporter(natsClient, NETWORK_ID, "");

        reporter.start();
        Thread.sleep(50);
        reporter.stop();

        assertTrue(natsClient.published().isEmpty());
    }

    @Test
    void publishesOnlyOnDueTicksAsTheTicksAdvance() {
        FakeNatsClient natsClient = FakeNatsClient.withoutRequests();
        HeapUsageReporter reporter = new HeapUsageReporter(natsClient, NETWORK_ID, SERVER_ID);

        for (int tick = 0; tick <= TICK_AT_NINETY_SECONDS; tick++) {
            reporter.reportIfDue();
        }

        int reportsInFirstMinute = TICK_AT_ONE_MINUTE + 1;
        assertEquals(reportsInFirstMinute + 1, natsClient.published().size());
    }

    @Test
    void skipsReportWhileDisconnected() {
        FakeNatsClient natsClient = FakeNatsClient.withoutRequests();
        natsClient.disconnect();
        HeapUsageReporter reporter = new HeapUsageReporter(natsClient, NETWORK_ID, SERVER_ID);

        reporter.reportIfDue();

        assertTrue(natsClient.published().isEmpty());
    }

    @Test
    void failedPublishDoesNotEndTheRepeatingTask() {
        FakeNatsClient natsClient = FakeNatsClient.withoutRequests();
        natsClient.failPublishWith(new IllegalStateException("connection closed"));
        HeapUsageReporter reporter = new HeapUsageReporter(natsClient, NETWORK_ID, SERVER_ID);

        assertDoesNotThrow(reporter::reportIfDue);
    }

    @Test
    void outOfMemoryErrorDoesNotEndTheRepeatingTask() {
        FakeNatsClient natsClient = FakeNatsClient.withoutRequests();
        natsClient.failPublishWith(new OutOfMemoryError("Java heap space"));
        HeapUsageReporter reporter = new HeapUsageReporter(natsClient, NETWORK_ID, SERVER_ID);

        assertDoesNotThrow(reporter::reportIfDue);
    }
}
