package app.simplecloud.api.internal.nats;

import app.simplecloud.api.internal.networkcopy.NetworkCopy;
import app.simplecloud.api.internal.networkcopy.NetworkCopySynchronizer;
import app.simplecloud.api.internal.networkcopy.NetworkSnapshotLoader;
import app.simplecloud.api.internal.networkcopy.NetworkStateSubscriber;
import build.buf.gen.simplecloud.controller.v2.NetworkState;
import build.buf.gen.simplecloud.controller.v2.StateCopyMode;
import io.nats.client.Connection;
import io.nats.client.Message;
import io.nats.client.Nats;
import io.nats.client.Subscription;
import okhttp3.OkHttpClient;
import okhttp3.mockwebserver.MockResponse;
import okhttp3.mockwebserver.MockWebServer;
import okio.Buffer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import java.time.Duration;
import java.util.UUID;

import static app.simplecloud.api.internal.networkcopy.StateMessages.buildPulseAtRevision5;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class NetworkStateHandoverTest {
    private final String networkId = UUID.randomUUID().toString();
    private final String pulse = networkId + ".state.v1.pulse";
    private final String batch = networkId + ".state.v1.batch";

    @Test
    @Timeout(15)
    void lateMessagesFromTheOldConnectionCannotUndoRecovery() throws Exception {
        String url = System.getenv("NATS_TEST_URL");
        assumeTrue(url != null && !url.isBlank(), "set NATS_TEST_URL to run broker integration tests");

        try (Connection original = Nats.connect(url);
             Connection replacement = Nats.connect(url);
             MockWebServer controller = new MockWebServer()) {
            controller.enqueue(snapshot());
            controller.enqueue(snapshot());
            controller.enqueue(new MockResponse().setResponseCode(500));
            var activeConnection = new ActiveNatsConnection();
            var lifecycle = new NatsConnectionLifecycle(activeConnection);
            lifecycle.switchTo(original);
            var copy = new NetworkCopy(activeConnection);
            var loader = new NetworkSnapshotLoader(new OkHttpClient(), controller.url("/").toString(), networkId, "");
            var synchronizer = new NetworkCopySynchronizer(copy, loader);
            var subscriber = new NetworkStateSubscriber(networkId, activeConnection, copy, synchronizer);

            // Queue real broker messages, then control when each dispatcher delivers them.
            FakeNatsConnection dispatcher = FakeNatsConnection.withoutRequests();
            lifecycle.startSubscriber(subscriber, dispatcher.connection());
            byte[] answer = buildPulseAtRevision5().toByteArray();
            byte[] off = buildPulseAtRevision5().toBuilder().setCopyMode(StateCopyMode.STATE_COPY_MODE_OFF)
                    .build().toByteArray();
            dispatcher.deliver(pulse, receive(original, pulse, answer));
            assertTrue(copy.canAnswerReads());
            Message lateOff = receive(original, pulse, off);
            Message lateBatch = receive(original, batch, new byte[]{(byte) 0xff});

            lifecycle.switchTo(replacement);
            assertFalse(copy.canAnswerReads());
            dispatcher.deliver(pulse, receive(replacement, pulse, answer));
            assertTrue(copy.canAnswerReads());

            dispatcher.deliver(pulse, lateOff);
            dispatcher.deliver(batch, lateBatch);
            assertTrue(copy.canAnswerReads());
            dispatcher.deliver(pulse, receive(replacement, pulse, answer));
            assertEquals(2, controller.getRequestCount());
            lifecycle.closeSubscribers();
        }
    }

    private static Message receive(Connection connection, String subject, byte[] data) throws Exception {
        Subscription subscription = connection.subscribe(subject);
        connection.publish(subject, data);
        Message message = subscription.nextMessage(Duration.ofSeconds(2));
        assertNotNull(message);
        return message;
    }

    private static MockResponse snapshot() {
        NetworkState state = NetworkState.newBuilder()
                .setCopyMode(StateCopyMode.STATE_COPY_MODE_ANSWER)
                .setHistoryId(1).setRevision(5).build();
        return new MockResponse().setBody(new Buffer().write(state.toByteArray()));
    }
}
