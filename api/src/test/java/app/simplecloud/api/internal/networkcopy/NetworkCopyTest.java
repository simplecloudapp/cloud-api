package app.simplecloud.api.internal.networkcopy;

import app.simplecloud.api.internal.nats.FakeNatsClient;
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
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import static app.simplecloud.api.internal.networkcopy.SynchronizedNetwork.createBatch;
import static app.simplecloud.api.internal.networkcopy.SynchronizedNetwork.createPulse;
import static app.simplecloud.api.internal.networkcopy.SynchronizedNetwork.createSnapshot;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotSame;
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
        network.load(createSnapshot(5));
        Thread writer = startWaiting(() -> network.copy.catchUpWithWrite(createWriteAt("7")));

        network.receive(createBatch(5, 6));
        assertFalse(writer.join(Duration.ofMillis(100)));
        network.receive(createBatch(6, 7));

        assertTrue(writer.join(AT_ONCE));
        assertEquals(7, network.findReadableRevision());
    }

    @Test
    void anEventWaitsUntilTheCopyShowsIt() throws InterruptedException {
        network.load(createSnapshot(5));
        Thread handler = startWaiting(() -> network.copy.catchUpWithEvent(createEventAt("6")));

        network.receive(createBatch(5, 6));

        assertTrue(handler.join(AT_ONCE));
        assertEquals(6, network.findReadableRevision());
    }

    @Test
    void aWriteStopsWaitingWhenTheCopyIsDiscarded() throws InterruptedException {
        network.load(createSnapshot(5));
        Thread writer = startWaiting(() -> network.copy.catchUpWithWrite(createWriteAt("6")));

        network.receive(createBatch(8, 9));

        assertTrue(writer.join(AT_ONCE));
        assertNull(network.findReadableRevision());
    }

    @Test
    void aCopyThatMissesAWriteDoesNotAnswerUntilItShowsIt() throws InterruptedException {
        network.load(createSnapshot(5));

        network.copy.catchUpWithWrite(createWriteAt("6"));
        assertNull(network.findReadableRevision());
        network.receive(createPulse(5));
        assertNull(network.findReadableRevision());

        network.receive(createBatch(5, 6));
        assertEquals(6, network.findReadableRevision());
    }

    @Test
    void aWriteDoesNotWaitWhileTheControllerAnswersReads() {
        assertTimeout(AT_ONCE, () -> network.copy.catchUpWithWrite(createWriteAt("6")));
    }

    @Test
    void aWriteWithoutARevisionReloadsTheNetwork() throws InterruptedException {
        network.load(createSnapshot(5));

        network.copy.catchUpWithWrite(new ApiResponse<>(200, Map.of()));
        assertNull(network.findReadableRevision());

        network.advance(Duration.ofSeconds(30));
        network.load(createSnapshot(6));
        assertEquals(List.of("start", "no-revision"), network.takeLoadReasons());
    }

    @Test
    void aBatchThatIsStoredAfterADiscardIsNotReadableBeforeTheNextPulse() throws InterruptedException {
        network.load(createSnapshot(5));
        network.copy.catchUpWithWrite(new ApiResponse<>(200, Map.of()));

        network.copy.storeContents(NetworkCopies.createContents(createSnapshot(6).build()));

        assertNull(network.findReadableRevision());
    }

    @Test
    void theFirstReadsDoNotContinueOnTheThreadThatLoads() throws Exception {
        NetworkCopy startingCopy = new NetworkCopy(FakeNatsClient.withoutRequests());
        CompletableFuture<Thread> reader = startingCopy.findContentsAfterStart()
                .thenApply(contents -> Thread.currentThread());

        startingCopy.finishStart();

        assertNotSame(Thread.currentThread(), reader.get(1, TimeUnit.SECONDS));
    }

    @Test
    void anEventWithoutARevisionChangesNothing() throws InterruptedException {
        network.load(createSnapshot(5));

        network.copy.catchUpWithEvent(NatsMessage.builder().subject("event").build());

        assertEquals(5, network.findReadableRevision());
    }

    @Test
    void aRevisionOfAnEndedHistoryNoLongerCountsAfterTheNextPulse() throws InterruptedException {
        network.load(createSnapshot(5));
        network.natsClient.disconnect();
        network.copy.catchUpWithEvent(createEventAt("8", "3"));
        network.natsClient.reconnect();
        assertNull(network.findReadableRevision());

        network.receive(createPulse(5));

        assertEquals(5, network.findReadableRevision());
    }

    @Test
    void revisionsAreUnsigned() throws InterruptedException {
        network.load(createSnapshot(Long.MAX_VALUE));
        network.receive(createBatch(Long.MAX_VALUE, Long.MIN_VALUE));

        assertTimeout(AT_ONCE, () -> network.copy.catchUpWithWrite(createWriteAt("9223372036854775808")));

        assertEquals(Long.MIN_VALUE, network.findReadableRevision());
    }

    private static ApiResponse<?> createWriteAt(String revision) {
        return new ApiResponse<>(200, Map.of(
                "x-sc-state-history", List.of(Long.toString(SynchronizedNetwork.HISTORY)),
                "x-sc-state-revision", List.of(revision)
        ));
    }

    private static Message createEventAt(String revision) {
        return createEventAt(Long.toString(SynchronizedNetwork.HISTORY), revision);
    }

    private static Message createEventAt(String historyId, String revision) {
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
