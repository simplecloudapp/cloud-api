package app.simplecloud.api.internal;

import app.simplecloud.api.CloudApi;
import app.simplecloud.api.CloudApiOptions;
import app.simplecloud.api.cache.CacheConfig;
import app.simplecloud.api.internal.connection.BrokerConnection;
import app.simplecloud.api.internal.nats.NatsFailoverConnectionManager;
import app.simplecloud.api.internal.nats.NatsSubscriber;
import app.simplecloud.api.internal.networkcopy.NetworkCopy;
import app.simplecloud.api.web.ApiClient;
import build.buf.gen.simplecloud.controller.v2.NetworkState;
import build.buf.gen.simplecloud.controller.v2.StateCopyMode;
import build.buf.gen.simplecloud.controller.v2.StatePersistentServer;
import build.buf.gen.simplecloud.controller.v2.StatePulse;
import build.buf.gen.simplecloud.controller.v2.StateServer;
import build.buf.gen.simplecloud.controller.v2.StateServerGroup;
import com.google.protobuf.ByteString;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import io.nats.client.Connection;
import io.nats.client.ConnectionListener;
import io.nats.client.Dispatcher;
import io.nats.client.MessageHandler;
import io.nats.client.Nats;
import io.nats.client.Subscription;
import okhttp3.ConnectionPool;
import okhttp3.OkHttpClient;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.File;
import java.io.IOException;
import java.lang.reflect.Field;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.UnaryOperator;

import static app.simplecloud.api.internal.networkcopy.StateMessages.buildStatePersistentServer;
import static app.simplecloud.api.internal.networkcopy.StateMessages.buildStateServerGroup;
import static app.simplecloud.api.internal.networkcopy.StateMessages.toUuidBytes;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class SharedResourcesTest {

    private static final String SUBJECT = "shared-test";
    private static final String NATS_SERVER = "nats-server";

    private static final String COPY_SERVER_ID = "00000000-0000-4000-8000-000000000201";
    private static final String COPY_GROUP_ID = "0a000000-0000-4000-8000-000000000301";
    private static final String COPY_PERSISTENT_SERVER_ID = "0c000000-0000-4000-8000-000000000401";
    private static final String COPY_GROUP_JSON = "{\"server_group_id\":\"" + COPY_GROUP_ID + "\",\"name\":\"lobby\","
            + "\"created_at\":\"2026-11-17T09:00:00Z\"}";
    private static final String COPY_PERSISTENT_SERVER_JSON = "{\"persistent_server_id\":\"" + COPY_PERSISTENT_SERVER_ID + "\","
            + "\"name\":\"survival\",\"created_at\":\"2026-11-17T09:00:00Z\"}";
    private static final String COPY_SERVER_LIST_JSON = "{\"servers\":[{\"server_id\":\"" + COPY_SERVER_ID + "\","
            + "\"server_group_id\":\"" + COPY_GROUP_ID + "\",\"numerical_id\":1,\"state\":\"AVAILABLE\"}]}";

    private static final AtomicInteger TEST_NETWORKS = new AtomicInteger();
    // Long enough for the failover manager to close the replaced connection after draining each of its dispatchers.
    private static final Duration AWAIT_TIMEOUT = Duration.ofSeconds(30);

    // Each test gets its own network, so an instance a failed test leaves open shares nothing with the next test.
    private final String networkId = "network-" + TEST_NETWORKS.incrementAndGet();
    private final List<String> requestComponents = new CopyOnWriteArrayList<>();
    private final AtomicInteger listReadCount = new AtomicInteger();
    private HttpServer controller;

    @BeforeEach
    void startController() throws Exception {
        controller = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        controller.createContext("/v0/players/online/count", exchange -> {
            requestComponents.add(exchange.getRequestHeaders().getFirst("X-SC-Component"));
            byte[] body = "{\"count\":0}".getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, body.length);
            try (var output = exchange.getResponseBody()) {
                output.write(body);
            }
        });
        controller.start();
    }

    @AfterEach
    void stopController() {
        controller.stop(0);
    }

    @Test
    void instancesWithEqualSettingsShareOneConnection() throws Exception {
        CloudApiOptions sharedOptions = options(UnaryOperator.identity());

        try (CloudApiImpl first = (CloudApiImpl) CloudApi.create(sharedOptions);
             CloudApiImpl second = (CloudApiImpl) CloudApi.create(sharedOptions)) {
            assertSame(natsConnectionManager(first), natsConnectionManager(second));
            assertSame(httpClient(first).connectionPool(), httpClient(second).connectionPool());
        }
    }

    @Test
    void anInstanceOnAnotherNetworkGetsItsOwnConnection() throws Exception {
        assertGetsItsOwnConnection(options(builder -> builder.networkId(networkId + "-other")));
    }

    @Test
    void anInstanceWithAnotherSecretGetsItsOwnConnection() throws Exception {
        assertGetsItsOwnConnection(options(builder -> builder.networkSecret("other-secret")));
    }

    @Test
    void anInstanceWithAnotherNatsUrlGetsItsOwnConnection() throws Exception {
        assertGetsItsOwnConnection(options(builder -> builder.natsUrl("nats://127.0.0.1:2")));
    }

    @Test
    void anInstanceWithAnotherFailoverDelayGetsItsOwnConnection() throws Exception {
        assertGetsItsOwnConnection(options(builder -> builder.natsFailoverReconnectAfter(Duration.ofSeconds(31))));
    }

    @Test
    void theSharedNatsConnectionStaysOpenUntilTheLastInstanceCloses() throws Exception {
        CloudApiOptions sharedOptions = options(UnaryOperator.identity());
        CloudApiImpl platformPlugin = (CloudApiImpl) CloudApi.create(sharedOptions);
        CloudApiImpl otherPlugin = (CloudApiImpl) CloudApi.create(sharedOptions);
        NatsFailoverConnectionManager sharedManager = natsConnectionManager(platformPlugin);

        platformPlugin.close();
        CloudApiImpl reenabledPlatformPlugin = (CloudApiImpl) CloudApi.create(sharedOptions);
        assertSame(sharedManager, natsConnectionManager(reenabledPlatformPlugin));
        assertFalse(isShutDown(sharedManager));

        otherPlugin.close();
        assertFalse(isShutDown(sharedManager));
        reenabledPlatformPlugin.close();
        assertTrue(isShutDown(sharedManager));
        try (CloudApiImpl afterRestart = (CloudApiImpl) CloudApi.create(sharedOptions)) {
            assertNotSame(sharedManager, natsConnectionManager(afterRestart));
        }
    }

    @Test
    void closingAnInstanceTwiceReleasesTheSharedConnectionOnce() throws Exception {
        CloudApiOptions sharedOptions = options(UnaryOperator.identity());

        try (CloudApiImpl remaining = (CloudApiImpl) CloudApi.create(sharedOptions)) {
            NatsFailoverConnectionManager sharedManager = natsConnectionManager(remaining);
            CloudApiImpl closingTwice = (CloudApiImpl) CloudApi.create(sharedOptions);

            closingTwice.close();
            closingTwice.close();

            assertFalse(isShutDown(sharedManager));
        }
    }

    @Test
    void closingAnInstanceClosesOnlyItsOwnEventDispatchers() throws Exception {
        CloudApiOptions sharedOptions = options(UnaryOperator.identity());

        try (CloudApiImpl remaining = (CloudApiImpl) CloudApi.create(sharedOptions)) {
            NatsFailoverConnectionManager sharedManager = natsConnectionManager(remaining);
            int remainingDispatchers = dispatcherCount(sharedManager);
            CloudApiImpl closing = (CloudApiImpl) CloudApi.create(sharedOptions);
            assertTrue(dispatcherCount(sharedManager) > remainingDispatchers);

            closing.close();

            assertEquals(remainingDispatchers, dispatcherCount(sharedManager));
        }
    }

    @Test
    void closedInstanceReportsItsNatsConnectionClosedAndRejectsPublishes() {
        CloudApiImpl closed = (CloudApiImpl) CloudApi.create(options(UnaryOperator.identity()));
        Connection connection = closed.getNatsConnection();

        closed.close();

        byte[] payload = new byte[0];
        assertEquals(Connection.Status.CLOSED, connection.getStatus());
        assertThrows(IllegalStateException.class, () -> connection.publish("closed-test", payload));
    }

    @Test
    void closingOneInstanceLeavesTheSharedHttpClientWorkingForTheOther() throws Exception {
        CloudApi closing = CloudApi.create(options(builder -> builder.component("closing-plugin")));
        try (CloudApi remaining = CloudApi.create(options(builder -> builder.component("remaining-plugin")))) {
            ConnectionPool closingPool = httpClient(closing).connectionPool();
            ConnectionPool remainingPool = httpClient(remaining).connectionPool();
            assertSame(closingPool, remainingPool);

            closing.close();

            ExecutorService remainingDispatcher = httpClient(remaining).dispatcher().executorService();
            assertFalse(remainingDispatcher.isShutdown());
            assertEquals(0, remaining.player().getOnlinePlayerCount().join());
        }
        assertEquals(List.of("remaining-plugin"), requestComponents);
    }

    @Test
    void instancesOnTheSharedHttpPoolKeepTheirOwnReadTimeouts() throws Exception {
        Duration shortReadTimeout = Duration.ofSeconds(7);
        Duration longReadTimeout = Duration.ofSeconds(9);

        try (CloudApi shortRead = CloudApi.create(options(builder -> builder.httpReadTimeout(shortReadTimeout)));
             CloudApi longRead = CloudApi.create(options(builder -> builder.httpReadTimeout(longReadTimeout)))) {
            assertSame(httpClient(shortRead).connectionPool(), httpClient(longRead).connectionPool());
            assertEquals(shortReadTimeout.toMillis(), httpClient(shortRead).readTimeoutMillis());
            assertEquals(longReadTimeout.toMillis(), httpClient(longRead).readTimeoutMillis());
        }
    }

    @Test
    void theLastCloseShutsDownTheSharedHttpClient() throws Exception {
        CloudApi first = CloudApi.create(options(UnaryOperator.identity()));
        CloudApi last = CloudApi.create(options(UnaryOperator.identity()));
        ExecutorService sharedDispatcher = httpClient(first).dispatcher().executorService();

        first.close();
        assertFalse(sharedDispatcher.isShutdown());

        last.close();
        assertTrue(sharedDispatcher.isShutdown());
    }

    @Test
    void failedConstructionReleasesTheSharedConnections() throws Exception {
        CloudApiImpl open = (CloudApiImpl) CloudApi.create(options(UnaryOperator.identity()));
        NatsFailoverConnectionManager natsManager = natsConnectionManager(open);
        ExecutorService httpDispatcher = httpClient(open).dispatcher().executorService();
        CloudApiOptions failingOptions = options(builder -> builder.cache(null));

        assertThrows(NullPointerException.class, () -> CloudApi.create(failingOptions));
        open.close();

        assertTrue(httpDispatcher.isShutdown());
        try (CloudApiImpl next = (CloudApiImpl) CloudApi.create(options(UnaryOperator.identity()))) {
            assertNotSame(natsManager, natsConnectionManager(next));
        }
    }

    @Test
    void constructionThatFailsAfterCreatingEventDispatchersClosesThem() throws Exception {
        try (CloudApiImpl open = (CloudApiImpl) CloudApi.create(options(UnaryOperator.identity()))) {
            NatsFailoverConnectionManager sharedManager = natsConnectionManager(open);
            int openDispatchers = dispatcherCount(sharedManager);
            CacheConfig missingBatchWindow = CacheConfig.builder()
                    .enabled(true)
                    .autoInvalidateOnEvents(true)
                    .eventBatchWindow(null)
                    .build();
            CloudApiOptions failingOptions = options(builder -> builder.cache(missingBatchWindow));

            assertThrows(NullPointerException.class, () -> CloudApi.create(failingOptions));

            assertEquals(openDispatchers, dispatcherCount(sharedManager));
        }
    }

    @Test
    void anInstanceWithAnotherControllerUrlGetsItsOwnNetworkCopy() throws Exception {
        CloudApiOptions sharedOptions = options(UnaryOperator.identity());
        CloudApiOptions otherControllerOptions = options(builder -> builder.controllerUrl("http://127.0.0.1:1"));

        try (CloudApiImpl first = (CloudApiImpl) CloudApi.create(sharedOptions);
             CloudApiImpl second = (CloudApiImpl) CloudApi.create(sharedOptions);
             CloudApiImpl otherController = (CloudApiImpl) CloudApi.create(otherControllerOptions)) {
            SharedResources firstResources = sharedResources(first);
            SharedResources secondResources = sharedResources(second);
            SharedResources otherResources = sharedResources(otherController);
            assertSame(firstResources, secondResources);
            assertNotSame(firstResources, otherResources);
            assertSame(firstResources.getNetworkCopy(), secondResources.getNetworkCopy());
            assertNotSame(firstResources.getNetworkCopy(), otherResources.getNetworkCopy());
        }
    }

    @Test
    void sharedResourcesStartTheirNetworkCopyAndCloseItOnRelease() throws Exception {
        CloudApiOptions uuidNetworkOptions = options(builder -> builder.networkId(UUID.randomUUID().toString()));
        SharedResources sharedResources = SharedResources.acquire(uuidNetworkOptions);
        NatsFailoverConnectionManager natsManager = natsConnectionManager(sharedResources);

        // No CloudApi instance was created, so the only dispatcher is the network copy's.
        int dispatchersWhileOpen = dispatcherCount(natsManager);
        sharedResources.release();
        int dispatchersAfterRelease = dispatcherCount(natsManager);

        assertEquals(1, dispatchersWhileOpen);
        assertEquals(0, dispatchersAfterRelease);
    }

    // The tests below run only with NATS_TEST_URL set to an isolated broker, such as nats://127.0.0.1:4222.
    // A test that starts and kills a broker of its own also needs nats-server on the PATH.
    @Test
    void instancesWithEqualNatsSettingsUseOneBrokerConnection() throws Exception {
        CloudApiOptions brokerOptions = options(builder -> builder.natsUrl(natsTestUrl()));

        try (CloudApiImpl first = (CloudApiImpl) CloudApi.create(brokerOptions);
             CloudApiImpl second = (CloudApiImpl) CloudApi.create(brokerOptions)) {
            assertEquals(awaitClientId(first), awaitClientId(second));
        }
    }

    @Test
    void closingAnInstanceStopsOnlyItsOwnSubscriptions() throws Exception {
        String url = natsTestUrl();
        CloudApiOptions brokerOptions = options(builder -> builder.natsUrl(url));
        BlockingQueue<String> remainingMessages = new ArrayBlockingQueue<>(10);
        BlockingQueue<String> closingMessages = new ArrayBlockingQueue<>(10);

        try (Connection publisher = Nats.connect(url);
             CloudApiImpl remaining = (CloudApiImpl) CloudApi.create(brokerOptions)) {
            CloudApiImpl closing = (CloudApiImpl) CloudApi.create(brokerOptions);
            awaitClientId(remaining);
            subscribeThroughDispatcher(remaining.getNatsConnection(), remainingMessages);
            subscribeThroughDispatcher(closing.getNatsConnection(), closingMessages);
            Subscription closingDirectSubscription = closing.getNatsConnection().subscribe(SUBJECT);
            remaining.getNatsConnection().flush(Duration.ofSeconds(5));

            closing.close();
            publish(publisher, "after-close");

            assertEquals("after-close", remainingMessages.poll(5, TimeUnit.SECONDS));
            remaining.getNatsConnection().flush(Duration.ofSeconds(5));
            assertNull(closingMessages.poll(500, TimeUnit.MILLISECONDS));
            assertFalse(closingDirectSubscription.isActive());
            assertEquals(Connection.Status.CONNECTED, remaining.getNatsConnection().getStatus());
        }
    }

    @Test
    void theLastCloseClosesTheBrokerConnection() throws Exception {
        CloudApiOptions brokerOptions = options(builder -> builder.natsUrl(natsTestUrl()));
        CloudApiImpl first = (CloudApiImpl) CloudApi.create(brokerOptions);
        CloudApiImpl last = (CloudApiImpl) CloudApi.create(brokerOptions);
        awaitClientId(first);
        Connection sharedConnection = natsConnectionManager(first).getConnection();

        first.close();
        assertEquals(Connection.Status.CONNECTED, sharedConnection.getStatus());

        last.close();
        assertEquals(Connection.Status.CLOSED, sharedConnection.getStatus());
    }

    @Test
    void closingTheLastInstanceDoesNotNotifyListenersOfAnAlreadyClosedInstance() throws Exception {
        CloudApiOptions brokerOptions = options(builder -> builder.natsUrl(natsTestUrl()));
        CloudApiImpl closedFirst = (CloudApiImpl) CloudApi.create(brokerOptions);
        CloudApiImpl last = (CloudApiImpl) CloudApi.create(brokerOptions);
        awaitClientId(last);
        Connection sharedConnection = natsConnectionManager(last).getConnection();
        List<ConnectionListener.Events> closedInstanceEvents = new CopyOnWriteArrayList<>();
        closedFirst.getNatsConnection().addConnectionListener((connection, type) -> closedInstanceEvents.add(type));

        closedFirst.close();
        last.close();

        assertEquals(Connection.Status.CLOSED, sharedConnection.getStatus());
        assertTrue(closedInstanceEvents.isEmpty());
    }

    @Test
    void aForcedReconnectResubscribesOnlyOpenInstances() throws Exception {
        assumeBrokerTestsEnabled();
        assumeTrue(isOnPath(NATS_SERVER), "put nats-server on the PATH to run the forced-reconnect test");
        BlockingQueue<String> remainingMessages = new ArrayBlockingQueue<>(10);
        BlockingQueue<String> closedInstanceMessages = new ArrayBlockingQueue<>(10);

        try (NatsServerProcess natsServer = NatsServerProcess.startOnFreePort()) {
            CloudApiOptions brokerOptions = options(builder -> builder
                    .natsUrl(natsServer.url())
                    .natsFailoverReconnectAfter(Duration.ofSeconds(1)));
            CloudApiImpl closedBeforeReconnect = (CloudApiImpl) CloudApi.create(brokerOptions);
            CloudApiImpl remaining = (CloudApiImpl) CloudApi.create(brokerOptions);
            CloudApiImpl closedAfterReconnect = (CloudApiImpl) CloudApi.create(brokerOptions);
            awaitClientId(remaining);
            NatsFailoverConnectionManager sharedManager = natsConnectionManager(remaining);
            Connection firstBrokerConnection = currentBrokerConnection(sharedManager);
            subscribeThroughDispatcher(closedBeforeReconnect.getNatsConnection(), closedInstanceMessages);
            subscribeThroughDispatcher(remaining.getNatsConnection(), remainingMessages);
            subscribeThroughDispatcher(closedAfterReconnect.getNatsConnection(), closedInstanceMessages);

            closedBeforeReconnect.close();
            natsServer.kill();
            awaitCondition(() -> isForcingReconnect(sharedManager));
            firstBrokerConnection.close();
            natsServer.start();
            awaitCondition(() -> currentBrokerConnection(sharedManager) != firstBrokerConnection);
            Connection newBrokerConnection = currentBrokerConnection(sharedManager);
            closedAfterReconnect.close();
            newBrokerConnection.flush(Duration.ofSeconds(5));

            try (Connection publisher = Nats.connect(natsServer.url())) {
                publish(publisher, "after-reconnect");
                publisher.flush(Duration.ofSeconds(5));
            }
            newBrokerConnection.flush(Duration.ofSeconds(5));

            assertEquals("after-reconnect", remainingMessages.poll(5, TimeUnit.SECONDS));
            // After both flushes the connection has read every delivery, so one means no other subscription matched.
            assertEquals(1, newBrokerConnection.getStatistics().getInMsgs());
            assertTrue(closedInstanceMessages.isEmpty());

            remaining.close();
            assertEquals(Connection.Status.CLOSED, newBrokerConnection.getStatus());
        }
    }

    @Test
    void aLateFirstConnectionStillStartsTheLoadAfterReadsHaveFallenBackToHttp() throws Exception {
        assumeBrokerTestsEnabled();
        assumeTrue(isOnPath(NATS_SERVER), "put nats-server on the PATH to run the late connection test");
        serveNetworkStateAndCountListReads();

        try (NatsServerProcess broker = NatsServerProcess.onFreePort()) {
            CloudApiOptions brokerOptions = options(builder -> builder
                    .natsUrl(broker.url())
                    .networkId(UUID.randomUUID().toString())
                    .disableCache());
            try (CloudApiImpl api = (CloudApiImpl) CloudApi.create(brokerOptions)) {
                var firstRead = api.server().findServerById(COPY_SERVER_ID);
                assertTrue(firstRead.get(6, TimeUnit.SECONDS).isPresent());
                assertEquals(1, listReadCount.get());

                broker.start();
                NetworkCopy copy = sharedResources(api).getNetworkCopy();
                awaitCondition(copy::canAnswerReads);
                readEachKindById(api);
                assertEquals(1, listReadCount.get());
            }
        }
    }

    @Test
    void readsAnswerFromTheCopyAfterAPulseAndGoToTheControllerFromABrokerDropUntilTheNextPulse() throws Exception {
        assumeBrokerTestsEnabled();
        assumeTrue(isOnPath(NATS_SERVER), "put nats-server on the PATH to run the broker drop test");
        String copyNetworkId = UUID.randomUUID().toString();
        serveNetworkStateAndCountListReads();

        try (NatsServerProcess natsServer = NatsServerProcess.startOnFreePort()) {
            CloudApiOptions brokerOptions = options(builder -> builder
                    .natsUrl(natsServer.url())
                    .networkId(copyNetworkId)
                    .disableCache());
            try (CloudApiImpl api = (CloudApiImpl) CloudApi.create(brokerOptions);
                 Connection controllerNats = Nats.connect(natsServer.url())) {
                NetworkCopy networkCopy = sharedResources(api).getNetworkCopy();
                awaitClientId(api);
                // The network copy subscribed before the connection became current, so after this flush the broker has
                // its subscriptions.
                api.getNatsConnection().flush(Duration.ofSeconds(5));
                publishPulse(controllerNats, copyNetworkId);
                awaitCondition(networkCopy::canAnswerReads);

                readEachKindById(api);
                assertEquals(0, listReadCount.get());

                natsServer.kill();
                awaitCondition(() -> api.getNatsConnection().getStatus() != Connection.Status.CONNECTED);
                api.server().findServerById(COPY_SERVER_ID).join();
                assertEquals(1, listReadCount.get());

                natsServer.start();
                awaitCondition(() -> api.getNatsConnection().getStatus() == Connection.Status.CONNECTED);
                api.server().findServerById(COPY_SERVER_ID).join();
                assertEquals(2, listReadCount.get());
            }
        }
    }

    @Test
    void forcedFailoverKeepsAConnectionThatRecoveredBeforeTheSwitch() throws Exception {
        assumeBrokerTestsEnabled();
        assumeTrue(isOnPath(NATS_SERVER), "put nats-server on the PATH to run the recovery test");

        try (NatsServerProcess broker = NatsServerProcess.startOnFreePort()) {
            NatsFailoverConnectionManager manager = new NatsFailoverConnectionManager(
                    broker.url(), networkId, "secret", Duration.ofSeconds(1)
            );
            try {
                awaitCondition(manager.getBrokerConnection()::isConnected);
                awaitCondition(() -> !isForcingReconnect(manager));
                Connection original = currentBrokerConnection(manager);

                broker.kill();
                awaitCondition(() -> isForcingReconnect(manager));
                // Let jnats recover before the replacement can take over the subscriptions.
                synchronized (bindLock(manager)) {
                    broker.start();
                    awaitCondition(() -> original.getStatus() == Connection.Status.CONNECTED);
                }

                awaitCondition(() -> !isForcingReconnect(manager));
                assertSame(original, currentBrokerConnection(manager));
            } finally {
                manager.shutdown();
            }
        }
    }

    @Test
    void forcedFailoverNotifiesSubscribersBeforeExposingTheReplacement() throws Exception {
        assumeBrokerTestsEnabled();
        assumeTrue(isOnPath(NATS_SERVER), "put nats-server on the PATH to run the forced-failover test");

        try (NatsServerProcess natsServer = NatsServerProcess.startOnFreePort()) {
            NatsFailoverConnectionManager manager = new NatsFailoverConnectionManager(
                    natsServer.url(), networkId, "secret", Duration.ofSeconds(1)
            );
            BrokerConnection brokerConnection = manager.getBrokerConnection();
            AtomicInteger firstConnectionCount = new AtomicInteger();
            List<Connection> connectionsAtNotification = new CopyOnWriteArrayList<>();
            try {
                manager.startSubscriber(new NatsSubscriber() {
                    @Override
                    public void start(Connection connection) {
                        assertSame(manager.getConnection(), connection);
                    }

                    @Override
                    public void onFirstConnection() {
                        firstConnectionCount.incrementAndGet();
                    }

                    @Override
                    public void close() {
                    }

                    @Override
                    public void onConnectionChanged() {
                        connectionsAtNotification.add(currentBrokerConnectionOrFail(manager));
                    }
                });
                awaitCondition(() -> firstConnectionCount.get() == 1);
                assertTrue(brokerConnection.isConnected());
                Connection firstBrokerConnection = currentBrokerConnection(manager);

                natsServer.kill();
                awaitCondition(() -> isForcingReconnect(manager));
                assertFalse(brokerConnection.isConnected());
                firstBrokerConnection.close();
                connectionsAtNotification.clear();
                natsServer.start();
                awaitCondition(() -> currentBrokerConnection(manager) != firstBrokerConnection);
                awaitCondition(() -> !isForcingReconnect(manager));

                assertFalse(connectionsAtNotification.isEmpty());
                for (Connection observed : connectionsAtNotification) {
                    assertSame(firstBrokerConnection, observed);
                }
                assertEquals(1, firstConnectionCount.get());
                assertTrue(brokerConnection.isConnected());
            } finally {
                manager.shutdown();
            }
        }
    }

    private void serveNetworkStateAndCountListReads() {
        byte[] snapshotBytes = buildNetworkState().toByteArray();
        controller.createContext("/v0/network-state", exchange -> respond(exchange, "application/x-protobuf", snapshotBytes));
        String groupListJson = "{\"server_groups\":[" + COPY_GROUP_JSON + "]}";
        String persistentServerListJson = "{\"persistent_servers\":[" + COPY_PERSISTENT_SERVER_JSON + "]}";
        controller.createContext("/v0/servers", exchange -> respondToListRead(exchange, COPY_SERVER_LIST_JSON));
        controller.createContext("/v0/server-groups", exchange -> respondToListRead(exchange, groupListJson));
        controller.createContext("/v0/persistent-servers", exchange -> respondToListRead(exchange, persistentServerListJson));
    }

    private void respondToListRead(HttpExchange exchange, String json) throws IOException {
        listReadCount.incrementAndGet();
        respond(exchange, "application/json", json.getBytes(StandardCharsets.UTF_8));
    }

    private static void respond(HttpExchange exchange, String contentType, byte[] body) throws IOException {
        exchange.getResponseHeaders().set("Content-Type", contentType);
        exchange.sendResponseHeaders(200, body.length);
        try (var output = exchange.getResponseBody()) {
            output.write(body);
        }
    }

    // Each kind through its own API class, as each class gets its own reference to the network copy.
    private static void readEachKindById(CloudApiImpl api) {
        assertTrue(api.server().findServerById(COPY_SERVER_ID).join().isPresent());
        assertTrue(api.group().findGroupById(COPY_GROUP_ID).join().isPresent());
        assertTrue(api.persistentServer().findPersistentServerById(COPY_PERSISTENT_SERVER_ID).join().isPresent());
    }

    private static void publishPulse(Connection controllerNats, String copyNetworkId) throws Exception {
        StatePulse pulse = StatePulse.newBuilder()
                .setHistoryId(1)
                .setRevision(1)
                .setCopyMode(StateCopyMode.STATE_COPY_MODE_ANSWER)
                .build();
        controllerNats.publish(copyNetworkId + ".state.v1.pulse", pulse.toByteArray());
        controllerNats.flush(Duration.ofSeconds(5));
    }

    private static NetworkState buildNetworkState() {
        StateServer stateServer = StateServer.newBuilder()
                .setId(toUuidBytes(COPY_SERVER_ID))
                .setServerGroupId(toUuidBytes(COPY_GROUP_ID))
                .setNumericalId(1)
                .setState("AVAILABLE")
                .setPropertiesJson(ByteString.copyFromUtf8("{}"))
                .build();
        StateServerGroup stateServerGroup = buildStateServerGroup(COPY_GROUP_ID, "lobby", "2026-11-17T09:00:00Z");
        StatePersistentServer statePersistentServer = buildStatePersistentServer(COPY_PERSISTENT_SERVER_ID, "survival", "2026-11-17T09:00:00Z");
        return NetworkState.newBuilder()
                .setCopyMode(StateCopyMode.STATE_COPY_MODE_ANSWER)
                .setHistoryId(1)
                .setRevision(1)
                .addServers(stateServer)
                .addServerGroups(stateServerGroup)
                .addPersistentServers(statePersistentServer)
                .build();
    }

    private void assertGetsItsOwnConnection(CloudApiOptions otherOptions) throws Exception {
        try (CloudApiImpl base = (CloudApiImpl) CloudApi.create(options(UnaryOperator.identity()));
             CloudApiImpl other = (CloudApiImpl) CloudApi.create(otherOptions)) {
            assertNotSame(natsConnectionManager(base), natsConnectionManager(other));
            assertNotSame(httpClient(base).connectionPool(), httpClient(other).connectionPool());
        }
    }

    // With the handler on the subscription, because the failover manager resubscribes only those after a reconnect.
    private static void subscribeThroughDispatcher(Connection connection, BlockingQueue<String> received) {
        MessageHandler handler = message -> received.add(new String(message.getData(), StandardCharsets.UTF_8));
        Dispatcher dispatcher = connection.createDispatcher();
        dispatcher.subscribe(SUBJECT, handler);
    }

    private static void publish(Connection publisher, String message) {
        publisher.publish(SUBJECT, message.getBytes(StandardCharsets.UTF_8));
    }

    private static String natsTestUrl() {
        assumeBrokerTestsEnabled();
        return System.getenv("NATS_TEST_URL");
    }

    private static void assumeBrokerTestsEnabled() {
        String url = System.getenv("NATS_TEST_URL");
        assumeTrue(url != null && !url.isBlank(), "set NATS_TEST_URL to run broker integration tests");
    }

    private static boolean isOnPath(String executable) {
        String path = System.getenv("PATH");
        if (path == null) {
            return false;
        }
        for (String directory : path.split(File.pathSeparator)) {
            if (Files.isExecutable(Path.of(directory, executable))) {
                return true;
            }
        }
        return false;
    }

    private static int awaitClientId(CloudApiImpl api) throws Exception {
        Connection connection = api.getNatsConnection();
        awaitCondition(() -> connection.getStatus() == Connection.Status.CONNECTED);
        return connection.getServerInfo().getClientId();
    }

    private static void awaitCondition(Condition condition) throws Exception {
        long deadline = System.nanoTime() + AWAIT_TIMEOUT.toNanos();
        while (!condition.holds()) {
            assertTrue(System.nanoTime() < deadline, "condition did not hold within " + AWAIT_TIMEOUT);
            Thread.sleep(10);
        }
    }

    private interface Condition {
        boolean holds() throws Exception;
    }

    private static NatsFailoverConnectionManager natsConnectionManager(CloudApiImpl api) throws ReflectiveOperationException {
        return natsConnectionManager(sharedResources(api));
    }

    private static SharedResources sharedResources(CloudApiImpl api) throws ReflectiveOperationException {
        Field sharedResourcesField = CloudApiImpl.class.getDeclaredField("sharedResources");
        sharedResourcesField.setAccessible(true);
        return (SharedResources) sharedResourcesField.get(api);
    }

    private static NatsFailoverConnectionManager natsConnectionManager(SharedResources sharedResources) throws ReflectiveOperationException {
        Field managerField = SharedResources.class.getDeclaredField("natsConnectionManager");
        managerField.setAccessible(true);
        return (NatsFailoverConnectionManager) managerField.get(sharedResources);
    }

    private static boolean isShutDown(NatsFailoverConnectionManager manager) throws ReflectiveOperationException {
        Field field = NatsFailoverConnectionManager.class.getDeclaredField("monitorExecutor");
        field.setAccessible(true);
        ExecutorService monitorExecutor = (ExecutorService) field.get(manager);
        return monitorExecutor.isShutdown();
    }

    private static Object bindLock(NatsFailoverConnectionManager manager) throws ReflectiveOperationException {
        Field field = NatsFailoverConnectionManager.class.getDeclaredField("bindLock");
        field.setAccessible(true);
        return field.get(manager);
    }

    private static boolean isForcingReconnect(NatsFailoverConnectionManager manager) throws ReflectiveOperationException {
        Field field = NatsFailoverConnectionManager.class.getDeclaredField("reconnecting");
        field.setAccessible(true);
        AtomicBoolean reconnecting = (AtomicBoolean) field.get(manager);
        return reconnecting.get();
    }

    private static Connection currentBrokerConnection(NatsFailoverConnectionManager manager) throws ReflectiveOperationException {
        Field field = NatsFailoverConnectionManager.class.getDeclaredField("connectionRef");
        field.setAccessible(true);
        AtomicReference<?> connectionRef = (AtomicReference<?>) field.get(manager);
        return (Connection) connectionRef.get();
    }

    // For a listener, which may not throw a checked exception.
    private static Connection currentBrokerConnectionOrFail(NatsFailoverConnectionManager manager) {
        try {
            return currentBrokerConnection(manager);
        } catch (ReflectiveOperationException e) {
            throw new AssertionError(e);
        }
    }

    private static int dispatcherCount(NatsFailoverConnectionManager manager) throws ReflectiveOperationException {
        Field field = NatsFailoverConnectionManager.class.getDeclaredField("dispatchers");
        field.setAccessible(true);
        List<?> dispatchers = (List<?>) field.get(manager);
        return dispatchers.size();
    }

    private static OkHttpClient httpClient(CloudApi api) throws ReflectiveOperationException {
        Field field = CloudApiImpl.class.getDeclaredField("apiClient");
        field.setAccessible(true);
        ApiClient apiClient = (ApiClient) field.get(api);
        return apiClient.getHttpClient();
    }

    private CloudApiOptions options(UnaryOperator<CloudApiOptions.Builder> customizer) {
        CloudApiOptions.Builder builder = CloudApiOptions.builder()
                .natsUrl("nats://127.0.0.1:1")
                .controllerUrl("http://127.0.0.1:" + controller.getAddress().getPort())
                .networkId(networkId)
                .networkSecret("secret");
        return customizer.apply(builder).build();
    }

    /**
     * A nats-server process that the test can kill and start again on the same port.
     */
    private static final class NatsServerProcess implements AutoCloseable {

        private static final String HOST = "127.0.0.1";

        private final int port;
        private Process process;

        private NatsServerProcess(int port) {
            this.port = port;
        }

        static NatsServerProcess onFreePort() throws IOException {
            return new NatsServerProcess(findFreePort());
        }

        static NatsServerProcess startOnFreePort() throws Exception {
            NatsServerProcess natsServer = onFreePort();
            natsServer.start();
            return natsServer;
        }

        String url() {
            return "nats://" + HOST + ":" + port;
        }

        void start() throws Exception {
            process = new ProcessBuilder(NATS_SERVER, "-a", HOST, "-p", String.valueOf(port))
                    .redirectErrorStream(true)
                    .redirectOutput(ProcessBuilder.Redirect.DISCARD)
                    .start();
            awaitCondition(this::acceptsConnections);
        }

        void kill() throws InterruptedException {
            process.destroyForcibly();
            process.waitFor();
        }

        @Override
        public void close() throws InterruptedException {
            if (process != null) {
                kill();
            }
        }

        private boolean acceptsConnections() {
            assertTrue(process.isAlive(), "nats-server exited");
            try (Socket ignored = new Socket(HOST, port)) {
                return true;
            } catch (IOException e) {
                return false;
            }
        }

        private static int findFreePort() throws IOException {
            try (ServerSocket socket = new ServerSocket(0, 0, InetAddress.getByName(HOST))) {
                return socket.getLocalPort();
            }
        }
    }
}
