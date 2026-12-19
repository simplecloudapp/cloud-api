package app.simplecloud.api.internal.event;

import app.simplecloud.api.internal.networkcopy.FakeStateController;
import app.simplecloud.api.internal.networkcopy.NatsNetworkCopySynchronizer;
import app.simplecloud.api.server.ServerState;
import io.nats.client.Message;
import io.nats.client.Subscription;
import io.nats.client.impl.Headers;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicBoolean;

import static app.simplecloud.api.internal.networkcopy.TestStates.HISTORY;
import static app.simplecloud.api.internal.networkcopy.TestStates.batch;
import static app.simplecloud.api.internal.networkcopy.TestStates.id;
import static app.simplecloud.api.internal.networkcopy.TestStates.server;
import static app.simplecloud.api.internal.networkcopy.TestStates.snapshot;
import static build.buf.gen.simplecloud.controller.v2.StateCopyMode.STATE_COPY_MODE_ANSWER;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ChangeEventDeliveryTest {

    private static final String SERVER_ID = id(1);

    private final FakeStateController controller = new FakeStateController();
    private final AtomicBoolean subscribed = new AtomicBoolean(true);
    private NatsNetworkCopySynchronizer synchronizer;
    private ChangeEventDelivery delivery;

    @BeforeEach
    void startAnswering() {
        controller.answerLoad(snapshot(STATE_COPY_MODE_ANSWER, 1)
                .addServers(server(SERVER_ID).setState("STARTING"))
                .build());
        synchronizer = controller.startSynchronizer();
        synchronizer.awaitStartup().join();
        delivery = new ChangeEventDelivery(synchronizer);
    }

    @AfterEach
    void closeSynchronizer() {
        synchronizer.close();
    }

    @Test
    void handsAnEventOverOnceTheCopyShowsItsChange() throws Exception {
        CompletableFuture<ServerState> stateSeenByHandler = new CompletableFuture<>();

        CompletableFuture.runAsync(() -> delivery.deliver(eventAtRevision("2"), "server available",
                event -> stateSeenByHandler.complete(readServerState())));

        assertThrows(TimeoutException.class, () -> stateSeenByHandler.get(200, TimeUnit.MILLISECONDS));
        controller.publishBatch(batch(1, 2).addServers(server(SERVER_ID).setState("AVAILABLE")).build());
        assertEquals(ServerState.AVAILABLE, stateSeenByHandler.get(1, TimeUnit.SECONDS));
    }

    @Test
    void skipsTheHandlerIfThePluginUnsubscribedWhileTheEventWaited() throws Exception {
        AtomicBoolean handled = new AtomicBoolean();

        CompletableFuture<Void> dispatch = CompletableFuture.runAsync(
                () -> delivery.deliver(eventAtRevision("2"), "server available", event -> handled.set(true)));
        assertThrows(TimeoutException.class, () -> dispatch.get(200, TimeUnit.MILLISECONDS));
        subscribed.set(false);
        controller.publishBatch(batch(1, 2).build());

        dispatch.get(1, TimeUnit.SECONDS);
        assertFalse(handled.get());
    }

    @Test
    void handsAnEventWithoutRevisionOverAtOnce() {
        AtomicBoolean handled = new AtomicBoolean();

        delivery.deliver(eventAtRevision(null), "server available", event -> handled.set(true));

        assertTrue(handled.get());
    }

    private ServerState readServerState() {
        return synchronizer.getAnsweringCopy().join().findServer(SERVER_ID).orElseThrow().getState();
    }

    /**
     * An event as the plugin's subscription receives it, with the revision headers the Controller sets.
     */
    private Message eventAtRevision(@Nullable String revisionNumber) {
        Headers headers = new Headers();
        if (revisionNumber != null) {
            headers.add("X-SC-State-History", Long.toUnsignedString(HISTORY));
            headers.add("X-SC-State-Revision", revisionNumber);
        }
        Subscription subscription = (Subscription) Proxy.newProxyInstance(
                Subscription.class.getClassLoader(),
                new Class<?>[]{Subscription.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "isActive" -> subscribed.get();
                    default -> throw new AssertionError("Unexpected subscription call: " + method.getName());
                });
        return (Message) Proxy.newProxyInstance(
                Message.class.getClassLoader(),
                new Class<?>[]{Message.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "getHeaders" -> headers;
                    case "getSubscription" -> subscription;
                    default -> throw new AssertionError("Unexpected message call: " + method.getName());
                });
    }
}
