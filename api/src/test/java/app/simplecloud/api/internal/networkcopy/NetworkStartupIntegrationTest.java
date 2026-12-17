package app.simplecloud.api.internal.networkcopy;

import app.simplecloud.api.CloudApi;
import app.simplecloud.api.CloudApiOptions;
import app.simplecloud.api.group.Group;
import app.simplecloud.api.group.GroupQuery;
import build.buf.gen.simplecloud.controller.v2.NetworkState;
import build.buf.gen.simplecloud.controller.v2.StateBatch;
import build.buf.gen.simplecloud.controller.v2.StateCopyMode;
import build.buf.gen.simplecloud.controller.v2.StateServerGroup;
import io.nats.client.Connection;
import io.nats.client.Nats;
import okhttp3.OkHttpClient;
import okhttp3.mockwebserver.Dispatcher;
import okhttp3.mockwebserver.MockResponse;
import okhttp3.mockwebserver.MockWebServer;
import okhttp3.mockwebserver.RecordedRequest;
import okio.Buffer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicInteger;

import static app.simplecloud.api.internal.networkcopy.StateMessages.buildPulseAtRevision5;
import static app.simplecloud.api.internal.networkcopy.StateMessages.buildStateServerGroup;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

@Timeout(15)
class NetworkStartupIntegrationTest {
    private final String networkId = UUID.randomUUID().toString();
    private final StateServerGroup lobby = buildStateServerGroup(UUID.randomUUID().toString(), "lobby", "2026-11-17T09:00:00Z");
    private final MockWebServer controller = new MockWebServer();
    private final CountDownLatch releaseSnapshot = new CountDownLatch(1);
    private MockResponse startup = snapshot(StateCopyMode.STATE_COPY_MODE_ANSWER);
    private final AtomicInteger loads = new AtomicInteger();
    private CloudApiOptions options;

    @BeforeEach
    void startController() throws Exception {
        String url = System.getenv("NATS_TEST_URL");
        assumeTrue(url != null && !url.isBlank(), "set NATS_TEST_URL to run broker integration tests");
        controller.setDispatcher(new Dispatcher() {
            @Override
            public MockResponse dispatch(RecordedRequest request) throws InterruptedException {
                if (!"/v0/network-state".equals(request.getPath())) {
                    return new MockResponse().setHeader("Content-Type", "application/json").setBody("{\"server_groups\":[]}");
                }
                int loadNumber = loads.incrementAndGet();
                if (loadNumber > 1) {
                    return snapshot(StateCopyMode.STATE_COPY_MODE_ANSWER);
                }
                releaseSnapshot.await(10, TimeUnit.SECONDS);
                return startup;
            }
        });
        controller.start();
        options = CloudApiOptions.builder().networkId(networkId).networkSecret("secret").disableCache()
                .natsUrl(url).controllerUrl(controller.url("/").toString().replaceFirst("/$", "")).build();
    }

    @AfterEach
    void stopController() throws Exception {
        releaseSnapshot.countDown();
        controller.close();
    }

    @Test
    void firstReadsAcrossPluginsShareOneSnapshotWithoutAPulse() throws Exception {
        try (CloudApi first = CloudApi.create(options); CloudApi second = CloudApi.create(options)) {
            GroupQuery query = GroupQuery.create();
            var groups = first.group().getAllGroups(query);
            query.filterByTag("missing");
            var servers = second.server().getAllServers();
            var persistent = first.persistentServer().getAllPersistentServers();
            List<CompletableFuture<Group>> lookups = new ArrayList<>();
            for (int i = 0; i < 50; i++) {
                lookups.add(second.group().getGroupByName("lobby"));
            }

            awaitStartupRequest();
            assertFalse(groups.isDone());
            assertFalse(servers.isDone());
            assertFalse(persistent.isDone());
            releaseSnapshot.countDown();

            assertEquals("lobby", groups.join().getFirst().getName());
            assertTrue(servers.join().isEmpty());
            assertTrue(persistent.join().isEmpty());
            for (var lookup : lookups) {
                assertSame(groups.join().getFirst(), lookup.join());
            }
            assertEquals(1, controller.getRequestCount());
        }
    }

    @Test
    void batchPublishedDuringStartupReachesTheCopyWithoutAPulse() throws Exception {
        try (Connection publisher = Nats.connect(options.getNatsUrl()); CloudApi api = CloudApi.create(options)) {
            awaitStartupRequest();
            StateBatch batch = StateBatch.newBuilder().setHistoryId(1).setBaseRevision(5).setRevision(6)
                    .addServerGroups(lobby.toBuilder().setName("spawn")).build();
            publisher.publish(networkId + ".state.v1.batch", batch.toByteArray());
            publisher.flush(Duration.ofSeconds(2));
            releaseSnapshot.countDown();

            awaitGroup(api, "spawn");
            assertEquals(1, controller.getRequestCount());
        }
    }

    @ParameterizedTest
    @EnumSource(value = StateCopyMode.class, names = {"STATE_COPY_MODE_OFF", "STATE_COPY_MODE_SYNC"})
    void onlyAnswerModeServesTheFirstReadLocally(StateCopyMode mode) throws Exception {
        startup = mode == StateCopyMode.STATE_COPY_MODE_OFF ? new MockResponse().setResponseCode(204) : snapshot(mode);
        releaseSnapshot.countDown();
        try (Connection publisher = Nats.connect(options.getNatsUrl()); CloudApi api = CloudApi.create(options)) {
            assertTrue(api.group().getAllGroups().join().isEmpty());
            awaitStartupRequest();
            assertTrue(controller.takeRequest().getPath().startsWith("/v0/server-groups"));

            publisher.publish(networkId + ".state.v1.pulse", buildPulseAtRevision5().toByteArray());
            awaitGroup(api, "lobby");
            assertEquals(mode == StateCopyMode.STATE_COPY_MODE_SYNC ? 1 : 2, loads.get());
        }
    }

    @Test
    void aLateFirstConnectionStillStartsTheLoadAfterReadsHaveFallenBackToHttp() throws Exception {
        var loader = new SnapshotLoader(new OkHttpClient(), options.getControllerUrl(), networkId, "secret");
        var synchronizer = new NetworkCopySynchronizer(loader, new TestConnectionStatus());
        var firstConnection = new CompletableFuture<Void>();
        releaseSnapshot.countDown();
        try (Connection connection = Nats.connect(options.getNatsUrl());
             var subscriber = new NetworkStateSubscriber(networkId, synchronizer)) {
            subscriber.start(connection);
            subscriber.loadInitialStateAfter(firstConnection);

            var mode = synchronizer.getNetworkCopy().awaitReadMode();
            assertEquals(ReadMode.HTTP, mode.get(5, TimeUnit.SECONDS));
            assertEquals(0, controller.getRequestCount());

            firstConnection.complete(null);
            awaitStartupRequest();
            while (synchronizer.getNetworkCopy().findReadableContents() == null) {
                Thread.sleep(10);
            }
            assertEquals(ReadMode.LOCAL, synchronizer.getNetworkCopy().awaitReadMode().join());
        }
    }

    @Test
    void aSnapshotWithoutAModeCannotAuthorizeLocalReads() throws Exception {
        startup = snapshot(StateCopyMode.STATE_COPY_MODE_UNSPECIFIED);
        releaseSnapshot.countDown();
        try (CloudApi api = CloudApi.create(options)) {
            assertTrue(api.group().getAllGroups().join().isEmpty());
            awaitStartupRequest();
            assertTrue(controller.takeRequest().getPath().startsWith("/v0/server-groups"));
        }
    }

    @Test
    void slowStartupReleasesReadsToHttpAfterThreeSeconds() throws Exception {
        try (CloudApi api = CloudApi.create(options)) {
            var groups = api.group().getAllGroups();
            awaitStartupRequest();
            assertFalse(groups.isDone());
            assertThrows(TimeoutException.class, () -> groups.get(1, TimeUnit.SECONDS));
            assertTrue(groups.get(4, TimeUnit.SECONDS).isEmpty());
            releaseSnapshot.countDown();
            awaitGroup(api, "lobby");
        }
    }

    private void awaitStartupRequest() throws InterruptedException {
        RecordedRequest request = controller.takeRequest(3, TimeUnit.SECONDS);
        assertNotNull(request);
        assertEquals("/v0/network-state", request.getPath());
        assertEquals("start", request.getHeader("X-SC-State-Load-Reason"));
    }

    private MockResponse snapshot(StateCopyMode mode) {
        NetworkState state = NetworkState.newBuilder().setCopyMode(mode)
                .setHistoryId(1).setRevision(5).addServerGroups(lobby).build();
        return new MockResponse().setBody(new Buffer().write(state.toByteArray()));
    }

    private static void awaitGroup(CloudApi api, String name) throws InterruptedException {
        while (api.group().getAllGroups().join().stream().noneMatch(group -> name.equals(group.getName()))) {
            Thread.sleep(10);
        }
    }
}
