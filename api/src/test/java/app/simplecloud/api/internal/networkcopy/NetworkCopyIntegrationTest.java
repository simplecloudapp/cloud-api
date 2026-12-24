package app.simplecloud.api.internal.networkcopy;

import app.simplecloud.api.CloudApi;
import app.simplecloud.api.CloudApiException;
import app.simplecloud.api.CloudApiOptions;
import app.simplecloud.api.group.Group;
import app.simplecloud.api.group.GroupQuery;
import app.simplecloud.api.internal.nats.NatsServerProcess;
import app.simplecloud.api.persistentserver.PersistentServerQuery;
import app.simplecloud.api.server.ServerQuery;
import build.buf.gen.simplecloud.controller.v2.NetworkState;
import build.buf.gen.simplecloud.controller.v2.ServerGroupDeletedEvent;
import build.buf.gen.simplecloud.controller.v2.ServerGroupUpdatedEvent;
import build.buf.gen.simplecloud.controller.v2.StateBatch;
import com.google.protobuf.ByteString;
import com.google.protobuf.MessageLite;
import io.nats.client.Connection;
import io.nats.client.Nats;
import io.nats.client.impl.Headers;
import okhttp3.mockwebserver.Dispatcher;
import okhttp3.mockwebserver.MockResponse;
import okhttp3.mockwebserver.MockWebServer;
import okhttp3.mockwebserver.RecordedRequest;
import okio.Buffer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import static app.simplecloud.api.internal.networkcopy.StateRows.createId;
import static app.simplecloud.api.internal.networkcopy.StateRows.encodeId;
import static app.simplecloud.api.internal.networkcopy.StateRows.createGroup;
import static app.simplecloud.api.internal.networkcopy.StateRows.createPersistentServer;
import static app.simplecloud.api.internal.networkcopy.StateRows.createServer;
import static app.simplecloud.api.internal.networkcopy.SynchronizedNetwork.createBatch;
import static app.simplecloud.api.internal.networkcopy.SynchronizedNetwork.createPulse;
import static app.simplecloud.api.internal.networkcopy.SynchronizedNetwork.createSnapshot;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/** A whole client with a real broker. The test plays the controller. */
class NetworkCopyIntegrationTest {

    private static final String LOBBY = createId(1);
    private static final String LOBBY_1 = createId(2);
    private static final String BUILD = createId(3);
    private static final ByteString RED_PROPERTIES = ByteString.copyFromUtf8("{\"color\":\"red\"}");

    private final List<String> requests = new CopyOnWriteArrayList<>();
    private NatsServerProcess broker;
    private MockWebServer controller;
    private Connection controllerNats;
    private CloudApi cloudApi;

    @BeforeEach
    void start() throws Exception {
        assumeTrue(NatsServerProcess.isInstalled(), "put nats-server on the PATH to run the network copy test");
        broker = NatsServerProcess.startOnFreePort();
        controller = new MockWebServer();
        controller.setDispatcher(new Dispatcher() {
            @Override
            public MockResponse dispatch(RecordedRequest request) {
                return answer(request);
            }
        });
        controller.start();
        controllerNats = Nats.connect(broker.getUrl());
        cloudApi = CloudApi.create(CloudApiOptions.builder()
                .natsUrl(broker.getUrl())
                .controllerUrl("http://" + controller.getHostName() + ":" + controller.getPort())
                .networkId("network")
                .networkSecret("secret")
                .build());
        awaitCopy();
        forgetStartupRequests();
    }

    @AfterEach
    void stop() throws Exception {
        if (cloudApi != null) {
            cloudApi.close();
            controllerNats.close();
            controller.close();
            broker.close();
        }
    }

    @Test
    void readsNeedNoRequest() {
        assertEquals("lobby", cloudApi.group().getGroupById(LOBBY).join().getName());
        assertEquals("lobby", cloudApi.group().getGroupByName("lobby").join().getName());
        assertEquals(1, cloudApi.group().getAllGroups().join().size());
        assertEquals(1, cloudApi.server().getServerByNumericalId("lobby", 1).join().getNumericalId());
        assertEquals(1, cloudApi.server().getServersByGroup("lobby").join().size());
        assertEquals("build", cloudApi.persistentServer().getPersistentServerByName("build").join().getName());

        assertEquals(List.of(), requests);
    }

    @Test
    void invalidFiltersFailTheFuture() {
        assertInvalid(cloudApi.group().getAllGroups(GroupQuery.create().filterByTag("eu,us")));
        assertInvalid(cloudApi.group().findGroupByName(null));
        assertInvalid(cloudApi.server().getAllServers(ServerQuery.create().sortBy("name")));
        assertInvalid(cloudApi.server().getServersByGroup("lobby,game"));
        assertInvalid(cloudApi.server().findServerByNumericalId("lobby,game", 1));
        assertInvalid(cloudApi.persistentServer().getAllPersistentServers(PersistentServerQuery.create().limit(0)));
        assertInvalid(cloudApi.persistentServer().getPersistentServerByName(" build"));

        assertEquals(List.of(), requests);
    }

    private static void assertInvalid(CompletableFuture<?> read) {
        CompletionException failure = assertThrows(CompletionException.class, read::join);
        CloudApiException rejection = assertInstanceOf(CloudApiException.class, failure.getCause());
        assertEquals(CloudApiException.Reason.INVALID_REQUEST, rejection.getReason());
    }

    @Test
    void callersReadTheirOwnWriteToAGroup() throws Exception {
        CompletableFuture<Object> readAfterWrite = cloudApi.group()
                .updateGroupProperties(LOBBY, Map.of("color", "red"))
                .thenCompose(written -> cloudApi.group().getGroupById(LOBBY))
                .thenApply(lobby -> lobby.getProperties().get("color"));

        assertReadsRedAfter(
                createBatch(5, 6).addServerGroups(createGroup(1, "lobby").setPropertiesJson(RED_PROPERTIES)),
                readAfterWrite
        );
    }

    @Test
    void callersReadTheirOwnWriteToAServer() throws Exception {
        CompletableFuture<Object> readAfterWrite = cloudApi.server()
                .updateServerProperties(LOBBY_1, Map.of("color", "red"))
                .thenCompose(written -> cloudApi.server().getServerById(LOBBY_1))
                .thenApply(server -> server.getProperties().get("color"));

        assertReadsRedAfter(
                createBatch(5, 6).addServers(createServer(2, 1).setPropertiesJson(RED_PROPERTIES)),
                readAfterWrite
        );
    }

    @Test
    void callersReadTheirOwnWriteToAPersistentServer() throws Exception {
        CompletableFuture<Object> readAfterWrite = cloudApi.persistentServer()
                .updatePersistentServerProperties(BUILD, Map.of("color", "red"))
                .thenCompose(written -> cloudApi.persistentServer().getPersistentServerById(BUILD))
                .thenApply(build -> build.getProperties().get("color"));

        assertReadsRedAfter(
                createBatch(5, 6)
                        .addPersistentServers(createPersistentServer(3, "build").setPropertiesJson(RED_PROPERTIES)),
                readAfterWrite
        );
    }

    private void assertReadsRedAfter(StateBatch.Builder batch, CompletableFuture<Object> readAfterWrite) throws Exception {
        assertThrows(TimeoutException.class, () -> readAfterWrite.get(300, TimeUnit.MILLISECONDS));
        publish("state.v1.batch", batch.build(), null);

        assertEquals("red", readAfterWrite.get(5, TimeUnit.SECONDS));
        assertEquals(1, requests.size());
    }

    @Test
    void eventHandlersReadWhatTheEventAnnounces() throws Exception {
        BlockingQueue<String> names = new LinkedBlockingQueue<>();
        cloudApi.event().group().onUpdated(event -> names.add(cloudApi.group().getGroupById(LOBBY).join().getName()));
        giveSubscriptionsTime();

        ServerGroupUpdatedEvent event = ServerGroupUpdatedEvent.newBuilder().setServerGroupId(LOBBY).build();
        publish("event.group.updated", event, createRevisionHeaders("6"));
        assertNull(names.poll(300, TimeUnit.MILLISECONDS));
        publish("state.v1.batch", createBatch(5, 6).addServerGroups(createGroup(1, "renamed")).build(), null);

        assertEquals("renamed", names.poll(5, TimeUnit.SECONDS));
        assertEquals(List.of(), requests);
    }

    @Test
    void theControllerAnswersFromALostConnectionUntilTheNextPulse() throws Exception {
        BlockingQueue<String> events = new LinkedBlockingQueue<>();
        cloudApi.event().group().onDeleted(event -> events.add(event.getServerGroupId()));

        broker.kill();
        awaitLostConnection();
        broker.start();
        controllerNats.close();
        controllerNats = Nats.connect(broker.getUrl());
        awaitEvent(events);

        assertFalse(isAnsweredByCopy());
        awaitCopy();
    }

    private void awaitLostConnection() throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
        while (isAnsweredByCopy()) {
            assertTrue(System.nanoTime() < deadline, "the copy still answers");
            Thread.sleep(10);
        }
    }

    /** An event arrives once the client is connected and subscribed again. */
    private void awaitEvent(BlockingQueue<String> events) throws Exception {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(20);
        ServerGroupDeletedEvent event = ServerGroupDeletedEvent.newBuilder().setServerGroupId(LOBBY).build();
        while (events.poll(50, TimeUnit.MILLISECONDS) == null) {
            assertTrue(System.nanoTime() < deadline, "the client does not connect again");
            publish("event.group.deleted", event, null);
        }
    }

    private MockResponse answer(RecordedRequest request) {
        String endpoint = request.getMethod() + " " + request.getRequestUrl().encodedPath();
        if (endpoint.equals("GET /v0/network-state")) {
            NetworkState snapshot = createSnapshot(5)
                    .addServerGroups(createGroup(1, "lobby"))
                    .addServers(createServer(2, 1).setServerGroupId(encodeId(LOBBY)))
                    .addPersistentServers(createPersistentServer(3, "build"))
                    .build();
            return new MockResponse().setBody(new Buffer().write(snapshot.toByteArray()));
        }
        requests.add(endpoint);
        return new MockResponse()
                .setHeader("Content-Type", "application/json")
                .setHeader("X-SC-State-History", "1")
                .setHeader("X-SC-State-Revision", "6")
                .setBody("{}");
    }

    private void awaitCopy() throws Exception {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(20);
        while (!isAnsweredByCopy()) {
            assertTrue(System.nanoTime() < deadline, "the copy does not answer");
            publish("state.v1.pulse", createPulse(5).build(), null);
            Thread.sleep(50);
        }
    }

    private void forgetStartupRequests() {
        cloudApi.cache().clear();
        requests.clear();
    }

    private boolean isAnsweredByCopy() {
        List<Group> groups = cloudApi.group().getAllGroups().join();
        return !groups.isEmpty();
    }

    /** The client subscribes on its own connection, so the broker can still miss the subscription. */
    private void giveSubscriptionsTime() throws InterruptedException {
        Thread.sleep(200);
    }

    private void publish(String subject, MessageLite message, Headers headers) throws Exception {
        controllerNats.publish("network." + subject, headers, message.toByteArray());
        controllerNats.flush(Duration.ofSeconds(5));
    }

    private static Headers createRevisionHeaders(String revision) {
        Headers headers = new Headers();
        headers.put("X-SC-State-History", "1");
        headers.put("X-SC-State-Revision", revision);
        return headers;
    }
}
