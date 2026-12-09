package app.simplecloud.api.testing;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import app.simplecloud.api.event.CloudEvent;
import app.simplecloud.api.event.Subscription;
import app.simplecloud.api.event.server.ServerDeletedEvent;
import app.simplecloud.api.event.server.ServerStartedEvent;
import app.simplecloud.api.event.server.ServerStoppedEvent;
import app.simplecloud.api.testing.event.TestEvents;
import app.simplecloud.api.testing.server.TestServer;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;

@CloudTest
class EventTest {

    @Test
    void apiSubscriptionsReceiveSimulatedEvents(TestCloud cloud) {
        List<String> started = new ArrayList<>();
        Subscription subscription = cloud.api().event().server().onStarted(event -> started.add(event.getServerId()));

        TestServer server = cloud.createGroup("lobby").startServer();
        subscription.unsubscribe();
        cloud.createGroup("bedwars").startServer();

        assertEquals(List.of(server.getServerId()), started);
    }

    @Test
    void oneHandlerCanListenToSeveralEventTypes(TestCloud cloud) {
        List<CloudEvent> events = new ArrayList<>();
        Consumer<CloudEvent> handler = events::add;
        cloud.api().event().server().onStarted(handler);
        cloud.api().event().server().onStopped(handler);

        TestServer server = cloud.createGroup("lobby").startServer();
        server.stop();

        assertEquals(2, events.size());
        assertInstanceOf(ServerStartedEvent.class, events.get(0));
        assertInstanceOf(ServerStoppedEvent.class, events.get(1));
    }

    @Test
    void publishedEventsAreStampedButDoNotChangeState(TestCloud cloud) {
        TestServer server = cloud.createGroup("lobby").startServer();
        var deleted = cloud.track(ServerDeletedEvent.class);

        cloud.publish(TestEvents.serverDeleted(server));

        ServerDeletedEvent event = deleted.single();
        assertEquals(cloud.networkId(), event.getNetworkId());
        assertEquals(cloud.now(), event.timestamp());
        assertTrue(server.isRunning());
    }

    @Test
    void trackerFiltersEvents(TestCloud cloud) {
        var lobbyStarts = cloud.track(
                ServerStartedEvent.class,
                event -> event.getServer().getGroup().getName().equals("lobby"));

        cloud.createGroup("lobby").startServer();
        cloud.createGroup("bedwars").startServer();

        assertEquals(1, lobbyStarts.count());
    }

    @Test
    void asyncEventsCanBeAwaited(TestCloud cloud) {
        cloud.asyncEvents(true);
        var started = cloud.track(ServerStartedEvent.class);

        cloud.createGroup("lobby").startServer();

        assertEquals(
                "lobby",
                started.awaitFirst(Duration.ofSeconds(2)).getServer().getGroup().getName());
    }

    @Test
    void awaitUntilWaitsForWorkDoneByAsyncHandlers(TestCloud cloud) {
        cloud.asyncEvents(true);
        List<String> started = new CopyOnWriteArrayList<>();
        cloud.api().event().server().onStarted(event -> started.add(event.getServerId()));

        TestServer server = cloud.createGroup("lobby").startServer();

        cloud.awaitUntil(() -> !started.isEmpty());
        assertEquals(List.of(server.getServerId()), started);
    }

    @Test
    void awaitUntilFailsWhenTheConditionIsNeverMet(TestCloud cloud) {
        assertThrows(AssertionError.class, () -> cloud.awaitUntil(() -> false, Duration.ofMillis(50)));
    }

    @Test
    void failingHandlerSurfacesInSyncMode(TestCloud cloud) {
        cloud.api().event().server().onStarted(event -> {
            throw new IllegalStateException("handler failed");
        });

        assertThrows(
                IllegalStateException.class, () -> cloud.createGroup("lobby").startServer());
    }

    @Test
    void timestampsFollowTheTestClock(TestCloud cloud) {
        var started = cloud.track(ServerStartedEvent.class);
        cloud.advanceTime(Duration.ofMinutes(5));

        cloud.createGroup("lobby").startServer();

        assertEquals(cloud.now(), started.single().timestamp());
    }
}
