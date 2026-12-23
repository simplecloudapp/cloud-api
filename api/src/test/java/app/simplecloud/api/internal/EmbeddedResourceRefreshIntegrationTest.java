package app.simplecloud.api.internal;

import app.simplecloud.api.CloudApi;
import app.simplecloud.api.CloudApiOptions;
import app.simplecloud.api.cache.CacheConfig;
import app.simplecloud.api.cache.EntityCacheConfig;
import app.simplecloud.api.cache.EntityType;
import app.simplecloud.api.cache.QueryKey;
import app.simplecloud.api.server.ServerApi;
import build.buf.gen.simplecloud.controller.v2.PersistentServerUpdatedEvent;
import build.buf.gen.simplecloud.controller.v2.ServerGroupUpdatedEvent;
import io.nats.client.Connection;
import io.nats.client.Nats;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.BooleanSupplier;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * Covers cached servers after another client edits the group or persistent server they embed, from
 * the event on the broker to the next read. Runs only with NATS_TEST_URL set to an isolated broker,
 * such as nats://127.0.0.1:4222.
 */
class EmbeddedResourceRefreshIntegrationTest {

    private static final String ID = "6f1c2d3e-4a5b-4c6d-8e7f-901234567890";
    private static final QueryKey GROUP = QueryKey.of("group", ID);
    private static final QueryKey PERSISTENT_SERVER = QueryKey.of("persistentServer", ID);

    // Each test gets its own network, so it sees no events of other tests on the same broker.
    private final String networkId = "network-" + UUID.randomUUID();
    private FakeController controller;
    private Connection publisher;
    private CloudApi api;

    @BeforeEach
    void connect() throws Exception {
        String natsUrl = System.getenv("NATS_TEST_URL");
        assumeTrue(natsUrl != null && !natsUrl.isBlank(), "set NATS_TEST_URL to run broker integration tests");
        controller = new FakeController();
        publisher = Nats.connect(natsUrl);
        api = CloudApi.create(CloudApiOptions.builder()
                .controllerUrl(controller.options().getControllerUrl())
                .natsUrl(natsUrl)
                .networkId(networkId)
                .networkSecret("secret")
                .cache(cacheThatOnlyEventsRefresh())
                .build());
    }

    @AfterEach
    void disconnect() throws Exception {
        if (api != null) {
            api.close();
        }
        if (publisher != null) {
            publisher.close();
        }
        if (controller != null) {
            controller.close();
        }
    }

    /** Entries never go stale during the test, so only the event can make a read return new data. */
    private static CacheConfig cacheThatOnlyEventsRefresh() {
        EntityCacheConfig neverStale = EntityCacheConfig.builder().staleTime(Duration.ofMinutes(1)).build();
        return CacheConfig.builder().entityConfig(EntityType.SERVER, neverStale).build();
    }

    @Test
    void groupUpdatedEvent_refreshesTheGroupInEveryServerLookup() throws Exception {
        byte[] event = ServerGroupUpdatedEvent.newBuilder()
                .setNetworkId(networkId).setServerGroupId(ID).build().toByteArray();

        assertRefreshesServers("server_group", "group.updated", event, PERSISTENT_SERVER);
    }

    @Test
    void persistentServerUpdatedEvent_refreshesThePersistentServerInEveryServerLookup() throws Exception {
        byte[] event = PersistentServerUpdatedEvent.newBuilder()
                .setNetworkId(networkId).setPersistentServerId(ID).build().toByteArray();

        assertRefreshesServers("persistent_server", "persistent-server.updated", event, GROUP);
    }

    private void assertRefreshesServers(
            String embeddedField, String eventName, byte[] event, QueryKey unrelated
    ) throws Exception {
        answerServersEmbedding(embeddedField, "before");
        assertEquals(List.of("before", "before", "before"), embeddedNames());
        api.cache().set(unrelated, "unrelated");
        answerServersEmbedding(embeddedField, "after");
        assertEquals(List.of("before", "before", "before"), embeddedNames(), "the servers must come from the cache");
        int requestsBeforeEvent = controller.requests().size();

        // Published until it arrives, because the subscription may not have reached the broker yet.
        awaitTrue(() -> {
            publisher.publish(networkId + ".event." + eventName, event);
            return api.cache().getKeys().equals(Set.of(unrelated));
        });

        assertEquals(requestsBeforeEvent, controller.requests().size(), "the event must not read anything");
        assertEquals(List.of("after", "after", "after"), embeddedNames());
    }

    private void answerServersEmbedding(String field, String name) {
        controller.answer("GET /v0/servers", 200, "{\"servers\":[{\"server_id\":\"" + ID + "\",\"numerical_id\":1,"
                + "\"" + field + "\":{\"id\":\"" + ID + "\",\"name\":\"" + name + "\",\"type\":\"SERVER\"}}]}");
    }

    /** The embedded name as the lookups by ID, by numerical ID and of all servers return it. */
    private List<String> embeddedNames() {
        ServerApi servers = api.server();
        return List.of(
                servers.getServerById(ID).join().getServerBase().getName(),
                servers.getServerByNumericalId("Lobby", 1).join().getServerBase().getName(),
                servers.getAllServers().join().getFirst().getServerBase().getName()
        );
    }

    private static void awaitTrue(BooleanSupplier condition) throws InterruptedException {
        long deadline = System.nanoTime() + Duration.ofSeconds(30).toNanos();
        while (!condition.getAsBoolean()) {
            assertTrue(System.nanoTime() < deadline, "the event did not reach the cache in time");
            Thread.sleep(20);
        }
    }
}
