package app.simplecloud.api.internal.event;

import app.simplecloud.api.event.Subscription;
import app.simplecloud.api.group.Group;
import app.simplecloud.api.internal.nats.FakeNatsConnection;
import app.simplecloud.api.internal.networkcopy.NetworkCopy;
import app.simplecloud.api.internal.networkcopy.NetworkCopySynchronizer;
import app.simplecloud.api.internal.networkcopy.NetworkSnapshotLoader;
import app.simplecloud.api.internal.networkcopy.NetworkStateSubscriber;
import build.buf.gen.simplecloud.controller.v2.NetworkState;
import build.buf.gen.simplecloud.controller.v2.StateCopyMode;
import build.buf.gen.simplecloud.controller.v2.StatePulse;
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
import org.junit.jupiter.api.Timeout;

import java.io.IOException;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static app.simplecloud.api.internal.networkcopy.StateMessages.buildBatchToRevision6;
import static app.simplecloud.api.internal.networkcopy.StateMessages.buildPulseAtRevision5;
import static app.simplecloud.api.internal.networkcopy.StateMessages.buildStateServerGroup;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTimeout;

class ResourceEventsTest {

    private static final String NETWORK_ID = "0d000000-0000-4000-8000-000000000001";
    private static final String EVENT_SUBJECT = NETWORK_ID + ".event.group.created";
    private static final String GROUP_ID = "00000000-0000-4000-8000-000000000201";

    private MockWebServer controllerHttp;
    private final FakeNatsConnection natsConnection = FakeNatsConnection.withoutRequests();
    private NetworkCopy networkCopy;
    private final AtomicInteger handlerCallCount = new AtomicInteger();
    private final AtomicReference<List<String>> groupsReadByHandler = new AtomicReference<>();
    private Subscription eventSubscription;

    @BeforeEach
    void startCopyAtRevisionFive() throws IOException, InterruptedException {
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
        ResourceEvents events = new ResourceEvents(natsConnection.connection(), NETWORK_ID, "group", networkCopy);
        eventSubscription = events.subscribe("created", message -> recordGroupsVisibleToHandler());
    }

    @AfterEach
    void stopController() throws IOException {
        controllerHttp.close();
    }

    @Test
    @Timeout(10)
    void groupCreatedHandlerCanReadTheNewGroup() throws InterruptedException {
        Headers publishedAtRevisionSix = new Headers()
                .put("X-SC-State-History", "1")
                .put("X-SC-State-Revision", "6");
        Thread eventThread = Thread.ofPlatform().start(() -> deliverQuietly(EVENT_SUBJECT, new byte[0], publishedAtRevisionSix));
        awaitSleepingOrDone(eventThread);

        byte[] groupCreated = buildBatchToRevision6().toBuilder()
                .addServerGroups(buildStateServerGroup(GROUP_ID, "lobby", "2026-11-17T09:00:00Z"))
                .build().toByteArray();
        deliver(NETWORK_ID + ".state.v1.batch", groupCreated, null);
        eventThread.join();

        assertEquals(List.of("lobby"), groupsReadByHandler.get());
    }

    @Test
    @Timeout(10)
    void eventWhoseSubscriptionEndsDuringTheWaitNeverReachesItsHandler() throws InterruptedException {
        Headers publishedAtRevisionSix = new Headers()
                .put("X-SC-State-History", "1")
                .put("X-SC-State-Revision", "6");
        Thread eventThread = Thread.ofPlatform().start(() -> deliverQuietly(EVENT_SUBJECT, new byte[0], publishedAtRevisionSix));
        awaitSleepingOrDone(eventThread);

        eventSubscription.unsubscribe();
        deliver(NETWORK_ID + ".state.v1.batch", buildBatchToRevision6().toByteArray(), null);
        eventThread.join();

        assertEquals(0, handlerCallCount.get());
    }

    @Test
    void eventWithoutRevisionHeadersReachesItsHandlerAtOnce() {
        assertTimeout(Duration.ofSeconds(1), () -> deliver(EVENT_SUBJECT, new byte[0], null));

        assertEquals(List.of(), groupsReadByHandler.get());
    }

    @Test
    void eventWithARevisionTheCopyLacksReachesItsHandlerAtOnceInModeSync() throws InterruptedException {
        StatePulse syncPulse = buildPulseAtRevision5().toBuilder()
                .setCopyMode(StateCopyMode.STATE_COPY_MODE_SYNC)
                .build();
        deliver(NETWORK_ID + ".state.v1.pulse", syncPulse.toByteArray(), null);
        Headers publishedAtRevisionSix = new Headers()
                .put("X-SC-State-History", "1")
                .put("X-SC-State-Revision", "6");

        assertTimeout(Duration.ofSeconds(1), () -> deliver(EVENT_SUBJECT, new byte[0], publishedAtRevisionSix));

        assertEquals(1, handlerCallCount.get());
        assertNull(groupsReadByHandler.get());
    }

    private void recordGroupsVisibleToHandler() {
        handlerCallCount.incrementAndGet();
        if (networkCopy.canAnswerReads()) {
            List<Group> groups = networkCopy.listGroups(null).join();
            groupsReadByHandler.set(groups.stream().map(Group::getName).toList());
        }
    }

    private void deliver(String subject, byte[] data, Headers headers) throws InterruptedException {
        Message message = NatsMessage.builder()
                .subject(subject)
                .headers(headers)
                .data(data)
                .build();
        natsConnection.deliver(subject, message);
    }

    private void deliverQuietly(String subject, byte[] data, Headers headers) {
        try {
            deliver(subject, data, headers);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    // A dispatcher that does not wait never sleeps, so this also returns once the event was handled.
    private static void awaitSleepingOrDone(Thread thread) {
        long deadline = System.nanoTime() + Duration.ofSeconds(5).toNanos();
        Thread.State state = thread.getState();
        while (state != Thread.State.TIMED_WAITING && state != Thread.State.TERMINATED && System.nanoTime() < deadline) {
            Thread.onSpinWait();
            state = thread.getState();
        }
        assertEquals(Thread.State.TIMED_WAITING, state, "the event did not wait for its revision");
    }
}
