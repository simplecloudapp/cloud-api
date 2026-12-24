package app.simplecloud.api.internal.networkcopy;

import app.simplecloud.api.CloudApi;
import app.simplecloud.api.CloudApiOptions;
import app.simplecloud.api.group.Group;
import app.simplecloud.api.group.GroupQuery;
import app.simplecloud.api.internal.nats.NatsServerProcess;
import app.simplecloud.api.persistentserver.PersistentServer;
import app.simplecloud.api.server.Server;
import build.buf.gen.simplecloud.controller.v2.StateBatch;
import build.buf.gen.simplecloud.controller.v2.StateCopyMode;
import io.nats.client.Connection;
import io.nats.client.Nats;
import okhttp3.mockwebserver.Dispatcher;
import okhttp3.mockwebserver.MockResponse;
import okhttp3.mockwebserver.MockWebServer;
import okhttp3.mockwebserver.RecordedRequest;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import java.time.Duration;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import static app.simplecloud.api.internal.networkcopy.StateRows.createGroup;
import static app.simplecloud.api.internal.networkcopy.SynchronizedNetwork.createBatch;
import static app.simplecloud.api.internal.networkcopy.SynchronizedNetwork.createResponse;
import static app.simplecloud.api.internal.networkcopy.SynchronizedNetwork.createSnapshot;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/** The first reads of a client with a real broker. The controller sends no pulse, and its lists are empty. */
@Timeout(20)
class NetworkCopyStartIntegrationTest {

    private final MockWebServer controller = new MockWebServer();
    private final CountDownLatch snapshotReleased = new CountDownLatch(1);
    private MockResponse snapshot = createResponse(createSnapshot(5).addServerGroups(createGroup(1, "lobby")));
    private NatsServerProcess broker;
    private CloudApiOptions options;

    @BeforeEach
    void start() throws Exception {
        assumeTrue(NatsServerProcess.isInstalled(), "put nats-server on the PATH to run the network copy test");
        broker = NatsServerProcess.startOnFreePort();
        controller.setDispatcher(new Dispatcher() {
            @Override
            public MockResponse dispatch(RecordedRequest request) throws InterruptedException {
                return answer(request);
            }
        });
        controller.start();
        options = CloudApiOptions.builder()
                .natsUrl(broker.getUrl())
                .controllerUrl("http://" + controller.getHostName() + ":" + controller.getPort())
                .networkId("network")
                .networkSecret("secret")
                .disableCache()
                .build();
    }

    private MockResponse answer(RecordedRequest request) throws InterruptedException {
        if (request.getPath().equals("/v0/network-state")) {
            snapshotReleased.await();
            return snapshot;
        }
        return new MockResponse().setHeader("Content-Type", "application/json").setBody("{}");
    }

    @AfterEach
    void stop() throws Exception {
        snapshotReleased.countDown();
        if (broker != null) {
            controller.close();
            broker.close();
        }
    }

    @Test
    void theFirstReadsOfAllClientsWaitForOneLoad() throws Exception {
        try (CloudApi first = CloudApi.create(options); CloudApi second = CloudApi.create(options)) {
            GroupQuery query = GroupQuery.create();
            CompletableFuture<List<Group>> groups = first.group().getAllGroups(query);
            query.filterByTag("changed after the call");
            CompletableFuture<List<Server>> servers = second.server().getAllServers();
            CompletableFuture<List<PersistentServer>> persistentServers = second.persistentServer().getAllPersistentServers();
            awaitLoad();
            assertFalse(groups.isDone() || servers.isDone() || persistentServers.isDone());

            snapshotReleased.countDown();

            assertEquals("lobby", groups.join().getFirst().getName());
            assertEquals(List.of(), servers.join());
            assertEquals(List.of(), persistentServers.join());
            assertEquals(1, controller.getRequestCount());
        }
    }

    @Test
    void aBatchDuringTheLoadIsNotLost() throws Exception {
        try (Connection controllerNats = Nats.connect(broker.getUrl()); CloudApi cloudApi = CloudApi.create(options)) {
            awaitLoad();
            StateBatch batch = createBatch(5, 6).addServerGroups(createGroup(1, "renamed")).build();
            controllerNats.publish("network.state.v1.batch", batch.toByteArray());
            controllerNats.flush(Duration.ofSeconds(5));

            snapshotReleased.countDown();

            awaitGroup(cloudApi, "renamed");
            assertEquals(1, controller.getRequestCount());
        }
    }

    @Test
    void theControllerAnswersAtOnceWhenCopiesAreOff() throws Exception {
        snapshot = new MockResponse().setResponseCode(204);
        snapshotReleased.countDown();

        assertTheControllerAnswersAfterTheLoad();
    }

    @Test
    void theControllerAnswersAtOnceWhenCopiesOnlySynchronize() throws Exception {
        snapshot = createResponse(createSnapshot(5)
                .setCopyMode(StateCopyMode.STATE_COPY_MODE_SYNC)
                .addServerGroups(createGroup(1, "lobby")));
        snapshotReleased.countDown();

        assertTheControllerAnswersAfterTheLoad();
    }

    @Test
    void theControllerAnswersAtOnceWhenTheLoadFails() throws Exception {
        snapshot = new MockResponse().setResponseCode(500);
        snapshotReleased.countDown();

        assertTheControllerAnswersAfterTheLoad();
    }

    private void assertTheControllerAnswersAfterTheLoad() throws Exception {
        try (CloudApi cloudApi = CloudApi.create(options)) {
            List<Group> groups = cloudApi.group().getAllGroups().get(2, TimeUnit.SECONDS);

            assertEquals(List.of(), groups);
            awaitLoad();
            assertTrue(controller.takeRequest().getPath().startsWith("/v0/server-groups"));
        }
    }

    @Test
    void theControllerAnswersAfterThreeSecondsUntilASlowLoadEnds() throws Exception {
        try (CloudApi cloudApi = CloudApi.create(options)) {
            CompletableFuture<List<Group>> groups = cloudApi.group().getAllGroups();

            assertThrows(TimeoutException.class, () -> groups.get(2, TimeUnit.SECONDS));
            assertEquals(List.of(), groups.get(2, TimeUnit.SECONDS));

            snapshotReleased.countDown();
            awaitGroup(cloudApi, "lobby");
        }
    }

    @Test
    void closingEndsTheWaitForABrokerThatIsDown() throws Exception {
        broker.kill();
        CloudApi cloudApi = CloudApi.create(options);
        CompletableFuture<List<Group>> groups = cloudApi.group().getAllGroups();

        cloudApi.close();

        groups.handle((result, failure) -> null).get(1, TimeUnit.SECONDS);
    }

    private void awaitLoad() throws InterruptedException {
        RecordedRequest load = controller.takeRequest(5, TimeUnit.SECONDS);
        assertNotNull(load, "the copy is not loaded at the start");
        assertEquals("/v0/network-state", load.getPath());
        assertEquals("start", load.getHeader("X-SC-State-Load-Reason"));
    }

    private static void awaitGroup(CloudApi cloudApi, String name) throws InterruptedException {
        while (!hasGroup(cloudApi, name)) {
            Thread.sleep(10);
        }
    }

    private static boolean hasGroup(CloudApi cloudApi, String name) {
        List<Group> groups = cloudApi.group().getAllGroups().join();
        return groups.stream().anyMatch(group -> group.getName().equals(name));
    }
}
