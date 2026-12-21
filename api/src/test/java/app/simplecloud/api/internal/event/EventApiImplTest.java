package app.simplecloud.api.internal.event;

import app.simplecloud.api.internal.nats.FakeNatsConnection;
import app.simplecloud.api.internal.networkcopy.NetworkCopy;
import app.simplecloud.api.internal.networkcopy.NetworkCopySynchronizer;
import app.simplecloud.api.internal.networkcopy.NetworkSnapshotLoader;
import app.simplecloud.api.internal.networkcopy.NetworkStateSubscriber;
import app.simplecloud.api.player.PlayerApi;
import build.buf.gen.simplecloud.controller.v2.NetworkState;
import build.buf.gen.simplecloud.controller.v2.StateCopyMode;
import io.nats.client.Message;
import io.nats.client.impl.Headers;
import io.nats.client.impl.NatsMessage;
import okhttp3.OkHttpClient;
import okhttp3.mockwebserver.MockResponse;
import okhttp3.mockwebserver.MockWebServer;
import okio.Buffer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.time.Duration;
import java.util.concurrent.atomic.AtomicInteger;

import static app.simplecloud.api.internal.networkcopy.StateMessages.buildPulseAtRevision5;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTimeout;
import static org.junit.jupiter.api.Assertions.assertTrue;

class EventApiImplTest {

    private static final String NETWORK_ID = "0d000000-0000-4000-8000-000000000001";
    // The profile change event never asks the player API.
    private static final PlayerApi NO_PLAYER_API = null;

    private MockWebServer controllerHttp;
    private final FakeNatsConnection natsConnection = FakeNatsConnection.withoutRequests();
    private NetworkCopy networkCopy;

    @BeforeEach
    void startCopyAtRevision5() throws IOException, InterruptedException {
        NetworkState snapshot = NetworkState.newBuilder()
                .setCopyMode(StateCopyMode.STATE_COPY_MODE_ANSWER)
                .setHistoryId(1)
                .setRevision(5)
                .build();
        controllerHttp = new MockWebServer();
        controllerHttp.enqueue(new MockResponse().setBody(new Buffer().write(snapshot.toByteArray())));
        controllerHttp.start();
        String controllerUrl = "http://" + controllerHttp.getHostName() + ":" + controllerHttp.getPort();
        NetworkSnapshotLoader loader = new NetworkSnapshotLoader(new OkHttpClient(), controllerUrl, NETWORK_ID, "");
        networkCopy = new NetworkCopy(natsConnection);
        var synchronizer = new NetworkCopySynchronizer(networkCopy, loader);
        var subscriber = new NetworkStateSubscriber(NETWORK_ID, natsConnection, networkCopy, synchronizer);
        subscriber.start(natsConnection.connection());
        deliver(NETWORK_ID + ".state.v1.pulse", buildPulseAtRevision5().toByteArray(), null);
    }

    @AfterEach
    void stopController() throws IOException {
        controllerHttp.close();
    }

    @Test
    void playerAndBlueprintEventsReachTheirHandlersAtOnceAlthoughTheCopyLacksTheirRevision() {
        EventApiImpl eventApi = new EventApiImpl(natsConnection.connection(), NETWORK_ID, NO_PLAYER_API, networkCopy);
        AtomicInteger handledEventCount = new AtomicInteger();
        eventApi.player().onProfileChanged(event -> handledEventCount.incrementAndGet());
        eventApi.blueprint().onCreated(event -> handledEventCount.incrementAndGet());
        assertTrue(networkCopy.canAnswerReads());

        assertTimeout(Duration.ofSeconds(1), () -> {
            deliverAtRevision6(NETWORK_ID + ".event.player.profile-changed");
            deliverAtRevision6(NETWORK_ID + ".event.blueprint.created");
        });

        assertEquals(2, handledEventCount.get());
    }

    private void deliverAtRevision6(String subject) throws InterruptedException {
        Headers publishedAtRevision6 = new Headers()
                .put("X-SC-State-History", "1")
                .put("X-SC-State-Revision", "6");
        deliver(subject, new byte[0], publishedAtRevision6);
    }

    private void deliver(String subject, byte[] data, Headers headers) throws InterruptedException {
        Message message = NatsMessage.builder()
                .subject(subject)
                .headers(headers)
                .data(data)
                .build();
        natsConnection.deliver(subject, message);
    }
}
