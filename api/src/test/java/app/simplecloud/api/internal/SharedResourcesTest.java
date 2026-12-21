package app.simplecloud.api.internal;

import app.simplecloud.api.CloudApi;
import app.simplecloud.api.CloudApiOptions;
import app.simplecloud.api.cache.CacheConfig;
import app.simplecloud.api.internal.nats.NatsFailoverConnectionManager;
import build.buf.gen.simplecloud.controller.v2.ServerGroupCreatedEvent;
import com.sun.net.httpserver.HttpServer;
import io.nats.client.Connection;
import io.nats.client.Dispatcher;
import io.nats.client.Nats;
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
import java.util.Map;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.UnaryOperator;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class SharedResourcesTest {

    private static final String NATS_SERVER = "nats-server";

    private static final AtomicInteger TEST_NETWORKS = new AtomicInteger();
    private static final Duration AWAIT_TIMEOUT = Duration.ofSeconds(30);

    // Each test gets its own network, so an instance a failed test leaves open shares nothing with the next test.
    private final String networkId = "network-" + TEST_NETWORKS.incrementAndGet();
    private final List<String> requestComponents = new CopyOnWriteArrayList<>();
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

        try (CloudApi first = CloudApi.create(sharedOptions);
             CloudApi second = CloudApi.create(sharedOptions)) {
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
        CloudApi platformPlugin = CloudApi.create(sharedOptions);
        CloudApi otherPlugin = CloudApi.create(sharedOptions);
        NatsFailoverConnectionManager sharedManager = natsConnectionManager(platformPlugin);

        platformPlugin.close();
        CloudApi reenabledPlatformPlugin = CloudApi.create(sharedOptions);
        assertSame(sharedManager, natsConnectionManager(reenabledPlatformPlugin));
        assertFalse(isShutDown(sharedManager));

        otherPlugin.close();
        assertFalse(isShutDown(sharedManager));
        reenabledPlatformPlugin.close();
        assertTrue(isShutDown(sharedManager));
        try (CloudApi afterRestart = CloudApi.create(sharedOptions)) {
            assertNotSame(sharedManager, natsConnectionManager(afterRestart));
        }
    }

    @Test
    void closingAnInstanceTwiceReleasesTheSharedConnectionOnce() throws Exception {
        CloudApiOptions sharedOptions = options(UnaryOperator.identity());

        try (CloudApi remaining = CloudApi.create(sharedOptions)) {
            NatsFailoverConnectionManager sharedManager = natsConnectionManager(remaining);
            CloudApi closingTwice = CloudApi.create(sharedOptions);

            closingTwice.close();
            closingTwice.close();

            assertFalse(isShutDown(sharedManager));
        }
    }

    @Test
    void closingAnInstanceClosesOnlyItsOwnEventDispatchers() throws Exception {
        CloudApiOptions sharedOptions = options(UnaryOperator.identity());

        try (CloudApi remaining = CloudApi.create(sharedOptions)) {
            NatsFailoverConnectionManager sharedManager = natsConnectionManager(remaining);
            int remainingDispatchers = dispatcherCount(sharedManager);
            CloudApi closing = CloudApi.create(sharedOptions);
            assertTrue(dispatcherCount(sharedManager) > remainingDispatchers);

            closing.close();

            assertEquals(remainingDispatchers, dispatcherCount(sharedManager));
        }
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
        CloudApi open = CloudApi.create(options(UnaryOperator.identity()));
        NatsFailoverConnectionManager natsManager = natsConnectionManager(open);
        ExecutorService httpDispatcher = httpClient(open).dispatcher().executorService();
        CloudApiOptions failingOptions = options(builder -> builder.cache(null));

        assertThrows(NullPointerException.class, () -> CloudApi.create(failingOptions));
        open.close();

        assertTrue(httpDispatcher.isShutdown());
        try (CloudApi next = CloudApi.create(options(UnaryOperator.identity()))) {
            assertNotSame(natsManager, natsConnectionManager(next));
        }
    }

    @Test
    void constructionThatFailsAfterCreatingEventDispatchersClosesThem() throws Exception {
        try (CloudApi open = CloudApi.create(options(UnaryOperator.identity()))) {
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

    // The tests below run only with NATS_TEST_URL set to an isolated broker, such as nats://127.0.0.1:4222.
    // The forced-reconnect test starts and kills a broker of its own, so it also needs nats-server on the PATH.
    @Test
    void instancesWithEqualNatsSettingsUseOneBrokerConnection() throws Exception {
        CloudApiOptions brokerOptions = options(builder -> builder.natsUrl(natsTestUrl()));

        try (CloudApi first = CloudApi.create(brokerOptions);
             CloudApi second = CloudApi.create(brokerOptions)) {
            assertSame(awaitBrokerConnection(first), awaitBrokerConnection(second));
        }
    }

    @Test
    void closingAnInstanceStopsOnlyItsOwnSubscriptions() throws Exception {
        String url = natsTestUrl();
        CloudApiOptions brokerOptions = options(builder -> builder.natsUrl(url).disableCache());
        BlockingQueue<String> remainingMessages = new ArrayBlockingQueue<>(10);
        BlockingQueue<String> closingMessages = new ArrayBlockingQueue<>(10);

        try (Connection publisher = Nats.connect(url);
             CloudApi remaining = CloudApi.create(brokerOptions);
             CloudApi closing = CloudApi.create(brokerOptions)) {
            Connection broker = awaitBrokerConnection(remaining);
            listenForGroups(remaining, remainingMessages);
            listenForGroups(closing, closingMessages);
            broker.flush(Duration.ofSeconds(5));

            publishGroupCreated(publisher, "before-close");
            assertEquals("before-close", remainingMessages.poll(5, TimeUnit.SECONDS));
            assertEquals("before-close", closingMessages.poll(5, TimeUnit.SECONDS));

            closing.close();
            broker.flush(Duration.ofSeconds(5));
            publishGroupCreated(publisher, "after-close");
            assertEquals("after-close", remainingMessages.poll(5, TimeUnit.SECONDS));
            broker.flush(Duration.ofSeconds(5));

            // Two deliveries before close and one after. A queued callback cannot hide a leaked subscription.
            assertEquals(3, broker.getStatistics().getInMsgs());
            assertTrue(closingMessages.isEmpty());
            assertEquals(Connection.Status.CONNECTED, broker.getStatus());
        }
    }

    @Test
    void theLastCloseClosesTheBrokerConnection() throws Exception {
        CloudApiOptions brokerOptions = options(builder -> builder.natsUrl(natsTestUrl()));
        try (CloudApi first = CloudApi.create(brokerOptions);
             CloudApi last = CloudApi.create(brokerOptions)) {
            Connection sharedConnection = awaitBrokerConnection(first);
            first.close();
            assertEquals(Connection.Status.CONNECTED, sharedConnection.getStatus());

            last.close();
            assertEquals(Connection.Status.CLOSED, sharedConnection.getStatus());
        }
    }

    @Test
    void theFirstSubscriptionInEachEventCategoryStartsOneBrokerDispatcher() throws Exception {
        CloudApiOptions brokerOptions = options(builder -> builder.natsUrl(natsTestUrl()).disableCache());
        try (CloudApi api = CloudApi.create(brokerOptions)) {
            Connection broker = awaitBrokerConnection(api);
            Map<?, ?> dispatchers = brokerDispatchers(broker);
            assertEquals(0, dispatchers.size());

            listenForGroups(api, new ArrayBlockingQueue<>(1));
            listenForGroups(api, new ArrayBlockingQueue<>(1));
            assertEquals(1, dispatchers.size());

            api.event().server().onStarted(event -> {});
            assertEquals(2, dispatchers.size());
        }
    }

    @Test
    void aStoppedDispatcherDoesNotPreventClosingTheRestOfTheSession() throws Exception {
        CloudApiOptions brokerOptions = options(builder -> builder.natsUrl(natsTestUrl()).disableCache());
        try (CloudApi remaining = CloudApi.create(brokerOptions);
             CloudApi closing = CloudApi.create(brokerOptions)) {
            Connection broker = awaitBrokerConnection(remaining);
            closing.event().group().onCreated(event -> {});
            Dispatcher first = (Dispatcher) brokerDispatchers(broker).values().iterator().next();
            closing.event().server().onStarted(event -> {});

            broker.closeDispatcher(first);
            closing.close();

            assertTrue(brokerDispatchers(broker).isEmpty());
            assertEquals(Connection.Status.CONNECTED, broker.getStatus());
        }
    }

    @Test
    void aScheduledRetryKeepsTheConnectionThatJnatsRecovered() throws Exception {
        assumeBrokerTestsEnabled();
        assumeTrue(isOnPath(NATS_SERVER), "put nats-server on the PATH to run the reconnect test");
        try (NatsServerProcess broker = NatsServerProcess.startOnFreePort()) {
            CloudApiOptions brokerOptions = options(builder -> builder
                    .disableCache()
                    .natsUrl(broker.url())
                    .natsFailoverReconnectAfter(Duration.ofSeconds(1)));
            try (CloudApiImpl client = new CloudApiImpl(brokerOptions)) {
                NatsFailoverConnectionManager manager = natsConnectionManager(client);
                Connection first = awaitBrokerConnection(client);
                broker.kill();
                // Give jnats a full reconnect interval before the next replacement attempt.
                awaitCondition(() -> retryDelay(manager).compareTo(Duration.ofSeconds(8)) >= 0);
                broker.start();
                awaitCondition(() -> first.getStatus() == Connection.Status.CONNECTED);
                awaitCondition(() -> retryDelay(manager).equals(Duration.ofSeconds(1)));
                assertSame(first, currentBrokerConnection(manager));
            }
        }
    }

    @Test
    void aForcedReconnectResubscribesOnlyOpenInstances() throws Exception {
        assumeBrokerTestsEnabled();
        assumeTrue(isOnPath(NATS_SERVER), "put nats-server on the PATH to run the forced-reconnect test");
        BlockingQueue<String> remainingMessages = new ArrayBlockingQueue<>(10);
        BlockingQueue<String> closedInstanceMessages = new ArrayBlockingQueue<>(10);

        try (NatsServerProcess natsServer = NatsServerProcess.startOnFreePort()) {
            CloudApiOptions brokerOptions = options(builder -> builder
                    .disableCache()
                    .natsUrl(natsServer.url())
                    .natsFailoverReconnectAfter(Duration.ofSeconds(1)));
            try (CloudApi closedBeforeReconnect = CloudApi.create(brokerOptions);
                 CloudApiImpl remaining = new CloudApiImpl(brokerOptions);
                 CloudApiImpl closedAfterReconnect = new CloudApiImpl(brokerOptions)) {
                NatsFailoverConnectionManager manager = natsConnectionManager(remaining);
                Connection first = awaitBrokerConnection(remaining);
                listenForGroups(closedBeforeReconnect, closedInstanceMessages);
                listenForGroups(remaining, remainingMessages);
                listenForGroups(closedAfterReconnect, closedInstanceMessages);
                first.flush(Duration.ofSeconds(5));

                closedBeforeReconnect.close();
                natsServer.kill();
                awaitCondition(() -> retryDelay(manager).compareTo(Duration.ofSeconds(1)) > 0);
                assertNotEquals(Connection.Status.CONNECTED, first.getStatus());
                assertFalse(remaining.isNatsConnected());

                first.close();
                natsServer.start();
                awaitCondition(() -> currentBrokerConnection(manager) != first);
                awaitCondition(() -> first.getStatus() == Connection.Status.CLOSED);
                Connection replacement = awaitBrokerConnection(remaining);
                closedAfterReconnect.close();
                assertFalse(closedAfterReconnect.isNatsConnected());
                assertTrue(remaining.isNatsConnected());
                replacement.flush(Duration.ofSeconds(5));

                try (Connection publisher = Nats.connect(natsServer.url())) {
                    publishGroupCreated(publisher, "after-reconnect");
                }
                assertEquals("after-reconnect", remainingMessages.poll(5, TimeUnit.SECONDS));
                replacement.flush(Duration.ofSeconds(5));
                assertEquals(1, replacement.getStatistics().getInMsgs());
                assertTrue(closedInstanceMessages.isEmpty());

                remaining.close();
                assertEquals(Connection.Status.CLOSED, replacement.getStatus());
            }
        }
    }

    private void assertGetsItsOwnConnection(CloudApiOptions otherOptions) throws Exception {
        try (CloudApi base = CloudApi.create(options(UnaryOperator.identity()));
             CloudApi other = CloudApi.create(otherOptions)) {
            assertNotSame(natsConnectionManager(base), natsConnectionManager(other));
            assertNotSame(httpClient(base).connectionPool(), httpClient(other).connectionPool());
        }
    }

    private static void listenForGroups(CloudApi api, BlockingQueue<String> received) {
        api.event().group().onCreated(event -> received.add(event.getServerGroupId()));
    }

    private void publishGroupCreated(Connection publisher, String groupId) throws Exception {
        ServerGroupCreatedEvent event = ServerGroupCreatedEvent.newBuilder()
                .setNetworkId(networkId)
                .setServerGroupId(groupId)
                .build();
        publisher.publish(networkId + ".event.group.created", event.toByteArray());
        publisher.flush(Duration.ofSeconds(5));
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

    private static Connection awaitBrokerConnection(CloudApi api) throws Exception {
        NatsFailoverConnectionManager manager = natsConnectionManager(api);
        awaitCondition(() -> {
            Connection broker = currentBrokerConnection(manager);
            return broker != null && broker.getStatus() == Connection.Status.CONNECTED;
        });
        return currentBrokerConnection(manager);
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

    // The SDK exposes events and requests. Only these lifecycle checks need the underlying objects.
    private static NatsFailoverConnectionManager natsConnectionManager(CloudApi api) throws ReflectiveOperationException {
        ClientResources resources = field(api, "resources", ClientResources.class);
        SharedResources shared = field(resources, "shared", SharedResources.class);
        return field(shared, "natsConnectionManager", NatsFailoverConnectionManager.class);
    }

    private static boolean isShutDown(NatsFailoverConnectionManager manager) throws ReflectiveOperationException {
        Object reconnector = field(manager, "reconnector", Object.class);
        return field(reconnector, "worker", ExecutorService.class).isShutdown();
    }

    private static Duration retryDelay(NatsFailoverConnectionManager manager) throws ReflectiveOperationException {
        Object reconnector = field(manager, "reconnector", Object.class);
        return field(reconnector, "retryDelay", Duration.class);
    }

    private static Connection currentBrokerConnection(NatsFailoverConnectionManager manager) throws ReflectiveOperationException {
        Object connection = field(manager, "sharedConnection", Object.class);
        return field(connection, "current", Connection.class);
    }

    private static Map<?, ?> brokerDispatchers(Connection broker) throws ReflectiveOperationException {
        return field(broker, "dispatchers", Map.class);
    }

    private static int dispatcherCount(NatsFailoverConnectionManager manager) throws ReflectiveOperationException {
        Object connection = field(manager, "sharedConnection", Object.class);
        synchronized (connection) {
            return field(connection, "dispatchers", Map.class).size();
        }
    }

    private static OkHttpClient httpClient(CloudApi api) throws ReflectiveOperationException {
        ClientResources resources = field(api, "resources", ClientResources.class);
        return resources.getApiClient().getHttpClient();
    }

    private static <T> T field(Object owner, String name, Class<T> type) throws ReflectiveOperationException {
        Field field = owner.getClass().getDeclaredField(name);
        field.setAccessible(true);
        return type.cast(field.get(owner));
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

        static NatsServerProcess startOnFreePort() throws Exception {
            NatsServerProcess natsServer = new NatsServerProcess(findFreePort());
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
            kill();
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
