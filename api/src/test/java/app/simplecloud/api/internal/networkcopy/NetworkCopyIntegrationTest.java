package app.simplecloud.api.internal.networkcopy;

import app.simplecloud.api.CloudApi;
import app.simplecloud.api.CloudApiOptions;
import app.simplecloud.api.group.Group;
import app.simplecloud.api.group.GroupQuery;
import app.simplecloud.api.internal.nats.NatsServerProcess;
import build.buf.gen.simplecloud.controller.v2.ServerGroupUpdatedEvent;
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
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

import static app.simplecloud.api.internal.networkcopy.StateRows.createId;
import static app.simplecloud.api.internal.networkcopy.StateRows.createGroup;
import static app.simplecloud.api.internal.networkcopy.SynchronizedNetwork.createBatch;
import static app.simplecloud.api.internal.networkcopy.SynchronizedNetwork.createPulse;
import static app.simplecloud.api.internal.networkcopy.SynchronizedNetwork.createSnapshot;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/** A whole client with a real broker. The test plays the controller. */
class NetworkCopyIntegrationTest {

    private static final String LOBBY = createId(1);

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
        assertEquals(List.of(), cloudApi.server().getAllServers().join());
        assertEquals(List.of(), cloudApi.persistentServer().getAllPersistentServers().join());

        assertEquals(List.of(), requests);
    }

    @Test
    void theControllerAnswersUnusualQueries() {
        cloudApi.group().getAllGroups(GroupQuery.create().filterByTag("eu,us")).join();

        assertEquals(List.of("GET /v0/server-groups"), requests);
    }

    @Test
    void callersReadTheirOwnWrite() throws Exception {
        CompletableFuture<Object> readAfterWrite = cloudApi.group()
                .updateGroupProperties(LOBBY, Map.of("color", "red"))
                .thenCompose(written -> cloudApi.group().getGroupById(LOBBY))
                .thenApply(lobby -> lobby.getProperties().get("color"));
        while (requests.isEmpty()) {
            Thread.sleep(1);
        }
        publish("state.v1.batch", createBatch(5, 6).addServerGroups(createGroup(1, "lobby").setPropertiesJson(
                ByteString.copyFromUtf8("{\"color\":\"red\"}"))).build(), null);

        assertEquals("red", readAfterWrite.get(5, TimeUnit.SECONDS));
        assertEquals(List.of("PATCH /v0/server-groups/properties"), requests);
    }

    @Test
    void eventHandlersReadWhatTheEventAnnounces() throws Exception {
        BlockingQueue<String> names = new LinkedBlockingQueue<>();
        cloudApi.event().group().onUpdated(event -> names.add(cloudApi.group().getGroupById(LOBBY).join().getName()));
        awaitSubscriptions();

        ServerGroupUpdatedEvent event = ServerGroupUpdatedEvent.newBuilder().setServerGroupId(LOBBY).build();
        publish("event.group.updated", event, createRevisionHeaders("6"));
        publish("state.v1.batch", createBatch(5, 6).addServerGroups(createGroup(1, "renamed")).build(), null);

        assertEquals("renamed", names.poll(5, TimeUnit.SECONDS));
        assertEquals(List.of(), requests);
    }

    private MockResponse answer(RecordedRequest request) {
        String endpoint = request.getMethod() + " " + request.getRequestUrl().encodedPath();
        if (endpoint.equals("GET /v0/network-state")) {
            byte[] snapshot = createSnapshot(5).addServerGroups(createGroup(1, "lobby")).build().toByteArray();
            return new MockResponse().setBody(new Buffer().write(snapshot));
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
        cloudApi.cache().clear();
        requests.clear();
    }

    private boolean isAnsweredByCopy() {
        List<Group> groups = cloudApi.group().getAllGroups().join();
        return !groups.isEmpty();
    }

    /** The client subscribes on its own connection, so the broker can still miss the subscription. */
    private void awaitSubscriptions() throws InterruptedException {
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
