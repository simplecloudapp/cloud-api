package app.simplecloud.api.internal.web;

import app.simplecloud.api.CloudApi;
import app.simplecloud.api.CloudApiOptions;
import app.simplecloud.api.internal.blueprint.BlueprintWriter;
import app.simplecloud.api.internal.cache.NoOpQueryCache;
import app.simplecloud.api.internal.group.GroupApiImpl;
import app.simplecloud.api.internal.networkcopy.NetworkCopies;
import app.simplecloud.api.internal.persistentserver.PersistentServerApiImpl;
import app.simplecloud.api.internal.player.PlayerApiImpl;
import app.simplecloud.api.internal.server.ServerApiImpl;
import app.simplecloud.api.web.ApiClient;
import app.simplecloud.api.web.Configuration;
import app.simplecloud.api.web.apis.BlueprintsApi;
import app.simplecloud.api.web.apis.PlayersApi;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ForkJoinPool;
import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;

class ComponentHeaderIsolationTest {
    private final List<String> components = new CopyOnWriteArrayList<>();
    private final List<String> credentials = new CopyOnWriteArrayList<>();
    private final List<String> networkIds = new CopyOnWriteArrayList<>();
    private HttpServer server;
    private ApiClient previousDefaultClient;

    @BeforeEach
    void startServer() throws Exception {
        previousDefaultClient = Configuration.getDefaultApiClient();
        Configuration.setDefaultApiClient(new ApiClient());
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/v0/players/online/count", exchange -> {
            components.add(exchange.getRequestHeaders().getFirst("X-SC-Component"));
            credentials.add(exchange.getRequestHeaders().getFirst("X-Network-Credential"));
            networkIds.add(exchange.getRequestHeaders().getFirst("X-Network-ID"));
            byte[] body = "{\"count\":0}".getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, body.length);
            try (var output = exchange.getResponseBody()) {
                output.write(body);
            }
        });
        server.start();
    }

    @AfterEach
    void stopServer() {
        if (server != null) {
            server.stop(0);
        }
        Configuration.setDefaultApiClient(previousDefaultClient);
    }

    @Test
    void requestsKeepTheirOwnComponentRegardlessOfConstructionOrder() {
        try (CloudApi untaggedBefore = CloudApi.create(options(null));
             CloudApi essentials = CloudApi.create(options("proxy-essentials"));
             CloudApi anotherPlugin = CloudApi.create(options("another-plugin"));
             CloudApi untaggedAfter = CloudApi.create(options(null));
             CloudApi blank = CloudApi.create(options("  "))) {
            for (CloudApi api : List.of(untaggedBefore, essentials, anotherPlugin, untaggedAfter, blank, essentials)) {
                assertEquals(0, api.player().getOnlinePlayerCount().join());
            }
        }

        assertEquals(Arrays.asList(null, "proxy-essentials", "another-plugin", null, null, "proxy-essentials"), components);
    }

    @Test
    void generatedRequestsKeepEachInstancesNetworkCredential() throws Exception {
        PlayerApiImpl first = playerApi(options(null, "network-1", "secret-1"));
        PlayerApiImpl second = playerApi(options(null, "network-2", "secret-2"));
        var defaultPlayers = new PlayersApi();
        defaultPlayers.setCustomBaseUrl(options(null).getControllerUrl());

        first.getOnlinePlayerCount().join();
        second.getOnlinePlayerCount().join();
        first.getOnlinePlayerCount().join();
        defaultPlayers.getOnlinePlayerCount("unconfigured");

        assertEquals(Arrays.asList("secret-1", "secret-2", "secret-1", null), credentials);
        assertEquals(List.of("network-1", "network-2", "network-1", "unconfigured"), networkIds);
    }

    @Test
    void createSharesOneApiClientAcrossAllApisAndOneConnectionPoolBetweenInstances() throws Exception {
        try (CloudApi first = CloudApi.create(options("proxy-essentials"));
             CloudApi second = CloudApi.create(options("another-plugin"))) {
            ApiClient firstClient = apiClient(first.player(), "playersApi");
            ApiClient secondClient = apiClient(second.player(), "playersApi");
            assertNotSame(firstClient, secondClient);
            assertSame(firstClient.getHttpClient().connectionPool(), secondClient.getHttpClient().connectionPool());
            assertNotSame(Configuration.getDefaultApiClient(), firstClient);
            assertNotSame(Configuration.getDefaultApiClient(), secondClient);

            for (CloudApi api : List.of(first, second)) {
                ApiClient client = apiClient(api.player(), "playersApi");
                assertSame(client, apiClient(api.server(), "serversApi"));
                assertSame(client, apiClient(api.group(), "serverGroupsApi"));
                assertSame(client, apiClient(api.persistentServer(), "persistentServersApi"));
                assertSame(client, apiClient(api.group(), "blueprintWriter", "blueprintsApi"));
                assertSame(client, apiClient(api.persistentServer(), "blueprintWriter", "blueprintsApi"));
            }
        }
    }

    @Test
    void constructingAnyFacadeDoesNotTagOtherInstancesOrTheGeneratedDefaultClient() throws Exception {
        PlayerApiImpl untagged = playerApi(options(null));
        var defaultPlayers = new PlayersApi();
        defaultPlayers.setCustomBaseUrl(options(null).getControllerUrl());
        List<Consumer<CloudApiOptions>> constructors = List.of(
                options -> new ServerApiImpl(options, new NoOpQueryCache(), NetworkCopies.createEmpty(), ApiClients.create(options), ForkJoinPool.commonPool()),
                ComponentHeaderIsolationTest::groupApi,
                ComponentHeaderIsolationTest::persistentServerApi,
                ComponentHeaderIsolationTest::playerApi
        );

        for (Consumer<CloudApiOptions> constructor : constructors) {
            constructor.accept(options("proxy-essentials"));
            untagged.getOnlinePlayerCount().join();
            defaultPlayers.getOnlinePlayerCount("network");
        }

        assertEquals(Collections.nCopies(constructors.size() * 2, null), components);
    }

    private static GroupApiImpl groupApi(CloudApiOptions options) {
        ApiClient http = ApiClients.create(options);
        BlueprintWriter blueprintWriter = new BlueprintWriter(options, new BlueprintsApi(http));
        return new GroupApiImpl(options, new NoOpQueryCache(), NetworkCopies.createEmpty(), http, blueprintWriter, ForkJoinPool.commonPool());
    }

    private static PersistentServerApiImpl persistentServerApi(CloudApiOptions options) {
        ApiClient http = ApiClients.create(options);
        BlueprintWriter blueprintWriter = new BlueprintWriter(options, new BlueprintsApi(http));
        return new PersistentServerApiImpl(options, new NoOpQueryCache(), NetworkCopies.createEmpty(), http, blueprintWriter, ForkJoinPool.commonPool());
    }

    private static PlayerApiImpl playerApi(CloudApiOptions options) {
        return new PlayerApiImpl(options, null, ApiClients.create(options), ForkJoinPool.commonPool());
    }

    private CloudApiOptions options(String component) {
        return options(component, "network", "secret");
    }

    private CloudApiOptions options(String component, String networkId, String credential) {
        return CloudApiOptions.builder()
                .controllerUrl("http://127.0.0.1:" + server.getAddress().getPort())
                .natsUrl("nats://127.0.0.1:1")
                .disableCache()
                .networkId(networkId)
                .networkSecret(credential)
                .component(component)
                .build();
    }

    private static ApiClient apiClient(Object owner, String... fieldPath) throws Exception {
        Object value = owner;
        for (String fieldName : fieldPath) {
            var field = value.getClass().getDeclaredField(fieldName);
            field.setAccessible(true);
            value = field.get(value);
        }
        return (ApiClient) value.getClass().getMethod("getApiClient").invoke(value);
    }
}
