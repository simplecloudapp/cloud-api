package app.simplecloud.api.internal.networkcopy;

import app.simplecloud.api.web.ApiResponse;
import io.nats.client.Message;
import io.nats.client.impl.Headers;
import io.nats.client.impl.NatsMessage;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.time.Duration;
import java.util.List;
import java.util.Map;

import static app.simplecloud.api.internal.networkcopy.SynchronizedNetwork.batch;
import static app.simplecloud.api.internal.networkcopy.SynchronizedNetwork.pulse;
import static app.simplecloud.api.internal.networkcopy.SynchronizedNetwork.snapshot;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTimeout;
import static org.junit.jupiter.api.Assertions.assertTrue;

class NetworkCopyTest {

    private static final Duration AT_ONCE = Duration.ofSeconds(1);

    private SynchronizedNetwork network;

    @BeforeEach
    void start() throws IOException {
        network = new SynchronizedNetwork();
    }

    @AfterEach
    void stop() throws IOException {
        network.close();
    }

    @Test
    void aWriteWaitsUntilTheCopyShowsIt() throws InterruptedException {
        network.load(snapshot(5));
        Thread writer = startWaiting(() -> network.copy.awaitWrite(writeAt("7")));

        network.receive(batch(5, 6));
        assertFalse(writer.join(Duration.ofMillis(100)));
        network.receive(batch(6, 7));

        assertTrue(writer.join(AT_ONCE));
        assertEquals(7, network.findReadableRevision());
    }

    @Test
    void anEventWaitsUntilTheCopyShowsIt() throws InterruptedException {
        network.load(snapshot(5));
        Thread handler = startWaiting(() -> network.copy.awaitEvent(eventAt("6")));

        network.receive(batch(5, 6));

        assertTrue(handler.join(AT_ONCE));
        assertEquals(6, network.findReadableRevision());
    }

    @Test
    void aWriteStopsWaitingWhenTheCopyIsDiscarded() throws InterruptedException {
        network.load(snapshot(5));
        Thread writer = startWaiting(() -> network.copy.awaitWrite(writeAt("6")));

        network.receive(batch(8, 9));

        assertTrue(writer.join(AT_ONCE));
        assertNull(network.findReadableRevision());
    }

    @Test
    void aCopyThatMissesAWriteDoesNotAnswerUntilItShowsIt() throws InterruptedException {
        network.load(snapshot(5));

        network.copy.awaitWrite(writeAt("6"));
        assertNull(network.findReadableRevision());
        network.receive(pulse(5));
        assertNull(network.findReadableRevision());

        network.receive(batch(5, 6));
        assertEquals(6, network.findReadableRevision());
    }

    @Test
    void aWriteDoesNotWaitWhileTheControllerAnswersReads() {
        assertTimeout(AT_ONCE, () -> network.copy.awaitWrite(writeAt("6")));
    }

    @Test
    void aWriteWithoutARevisionReloadsTheNetwork() throws InterruptedException {
        network.load(snapshot(5));

        network.copy.awaitWrite(new ApiResponse<>(200, Map.of()));
        assertNull(network.findReadableRevision());

        network.advance(Duration.ofSeconds(30));
        network.load(snapshot(6));
        assertEquals(List.of("start", "no-revision"), network.takeLoadReasons());
    }

    @Test
    void anEventWithoutARevisionChangesNothing() throws InterruptedException {
        network.load(snapshot(5));

        network.copy.awaitEvent(NatsMessage.builder().subject("event").build());

        assertEquals(5, network.findReadableRevision());
    }

    @Test
    void aRevisionOfAnEndedHistoryNoLongerCountsAfterTheNextPulse() throws InterruptedException {
        network.load(snapshot(5));
        network.natsClient.disconnect();
        network.copy.awaitEvent(eventAt("8", "3"));
        network.natsClient.reconnect();
        assertNull(network.findReadableRevision());

        network.receive(pulse(5));

        assertEquals(5, network.findReadableRevision());
    }

    @Test
    void revisionsAreUnsigned() throws InterruptedException {
        network.load(snapshot(Long.MAX_VALUE));
        network.receive(batch(Long.MAX_VALUE, Long.MIN_VALUE));

        assertTimeout(AT_ONCE, () -> network.copy.awaitWrite(writeAt("9223372036854775808")));

        assertEquals(Long.MIN_VALUE, network.findReadableRevision());
    }

    private static ApiResponse<?> writeAt(String revision) {
        return new ApiResponse<>(200, Map.of(
                "x-sc-state-history", List.of(Long.toString(SynchronizedNetwork.HISTORY)),
                "x-sc-state-revision", List.of(revision)
        ));
    }

    private static Message eventAt(String revision) {
        return eventAt(Long.toString(SynchronizedNetwork.HISTORY), revision);
    }

    private static Message eventAt(String historyId, String revision) {
        Headers headers = new Headers();
        headers.put("X-SC-State-History", historyId);
        headers.put("X-SC-State-Revision", revision);
        return NatsMessage.builder().subject("event").headers(headers).build();
    }

    private static Thread startWaiting(Runnable wait) throws InterruptedException {
        Thread thread = Thread.ofPlatform().daemon().start(wait);
        while (thread.getState() != Thread.State.TIMED_WAITING) {
            assertTrue(thread.isAlive(), "ended without waiting");
            Thread.sleep(1);
        }
        return thread;
    }
}
