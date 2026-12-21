package app.simplecloud.api.internal.networkcopy;

import app.simplecloud.api.internal.nats.FakeNatsConnection;
import build.buf.gen.simplecloud.controller.v2.NetworkState;
import build.buf.gen.simplecloud.controller.v2.StateBatch;
import build.buf.gen.simplecloud.controller.v2.StateCopyMode;
import com.google.protobuf.MessageLite;
import io.nats.client.impl.NatsMessage;
import okhttp3.HttpUrl;
import okhttp3.OkHttpClient;
import okhttp3.mockwebserver.Dispatcher;
import okhttp3.mockwebserver.MockResponse;
import okhttp3.mockwebserver.MockWebServer;
import okhttp3.mockwebserver.RecordedRequest;
import okio.Buffer;

import java.io.Closeable;
import java.io.IOException;
import java.time.Duration;
import java.util.List;
import java.util.Random;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * A local controller and a network copy synchronizer, for the tests of the API classes that read from the
 * copy. The synchronizer gets its messages through a fake NATS connection and loads the copy from this controller,
 * which also answers the HTTP reads and writes of the API.
 */
public final class LocalControllerWithCopy implements Closeable {

    private static final String SNAPSHOT_LOAD = "GET /v0/network-state";

    private final String networkId;
    private final NetworkState snapshot;
    private final Map<String, String> listResponses = new ConcurrentHashMap<>();
    private volatile String writeResponse;
    private volatile boolean sendRevision = true;
    private final List<RecordedRequest> requests = new CopyOnWriteArrayList<>();
    private final MockWebServer controllerHttp = new MockWebServer();
    private final FakeNatsConnection natsConnection = FakeNatsConnection.withoutRequests();
    private final NetworkCopy networkCopy;
    private final NetworkStateSubscriber subscriber;

    public LocalControllerWithCopy(String networkId, NetworkState snapshot) throws IOException {
        this.networkId = networkId;
        this.snapshot = snapshot.toBuilder().setCopyMode(StateCopyMode.STATE_COPY_MODE_ANSWER).build();
        controllerHttp.setDispatcher(new Dispatcher() {
            @Override
            public MockResponse dispatch(RecordedRequest request) {
                return respondTo(request);
            }
        });
        controllerHttp.start();
        NetworkSnapshotLoader loader = new NetworkSnapshotLoader(
                new OkHttpClient(), getControllerUrl(), networkId, "network-password"
        );
        TestClock clock = new TestClock();
        networkCopy = new NetworkCopy(clock, natsConnection, NetworkCopy.REVISION_WAIT_LIMIT);
        var loadPolicy = new SnapshotLoadPolicy(clock, new Random(1));
        var synchronizer = new NetworkCopySynchronizer(networkCopy, loader, loadPolicy);
        subscriber = new NetworkStateSubscriber(networkId, natsConnection, networkCopy, synchronizer, clock);
        subscriber.start(natsConnection.connection());
        // These tests drive the copy with pulses and do not simulate the initial NATS connection.
        networkCopy.finishInitialization();
    }

    public static NetworkCopy disconnectedNetworkCopy() {
        TestBrokerConnection connection = new TestBrokerConnection();
        connection.connected = false;
        NetworkCopy copy = new NetworkCopy(new TestClock(), connection, NetworkCopy.REVISION_WAIT_LIMIT);
        copy.finishInitialization();
        return copy;
    }

    public void assertReadableRevision(long expectedRevision) {
        NetworkContents contents = networkCopy.findReadableContents();
        assertNotNull(contents, "the copy should answer reads");
        assertEquals(expectedRevision, contents.revision().number());
    }

    public void reportConnectionChange() {
        subscriber.onConnectionChanged();
    }

    public void serveList(String route, String json) {
        listResponses.put(route, json);
    }

    public void replyToWritesWith(String json) {
        writeResponse = json;
    }

    public void omitRevisionHeaders() {
        sendRevision = false;
    }

    public String getControllerUrl() {
        return "http://" + controllerHttp.getHostName() + ":" + controllerHttp.getPort();
    }

    public NetworkCopy getNetworkCopy() {
        return networkCopy;
    }

    /**
     * Each request the controller got, as "METHOD /path", in order.
     */
    public List<String> getRequests() {
        return requests.stream().map(LocalControllerWithCopy::routeOf).toList();
    }

    /**
     * The full URL of each request the controller got, in the order of {@link #getRequests()}.
     */
    public List<HttpUrl> getRequestUrls() {
        return requests.stream().map(RecordedRequest::getRequestUrl).toList();
    }

    /**
     * Delivers a pulse or a batch, by its kind "pulse" or "batch", to the synchronizer on this thread.
     */
    public void receive(String kind, MessageLite message) throws InterruptedException {
        String subject = networkId + ".state.v1." + kind;
        NatsMessage natsMessage = NatsMessage.builder()
                .subject(subject)
                .data(message.toByteArray())
                .build();
        natsConnection.deliver(subject, natsMessage);
    }

    /**
     * Delivers the batch once the writer has sent {@code writeRoute} and sleeps in its wait for a revision. Fails if
     * the writer ends without that wait, or if the copy already held the batch's revision.
     */
    public void receiveOnceWaitingForARevision(Thread writer, String writeRoute, StateBatch batch) throws InterruptedException {
        Thread.State writerState = awaitWriteSentAndWriterSleepingOrDone(writer, writeRoute);
        assertTrue(getRequests().contains(writeRoute), "the writer ended without sending " + writeRoute + ", the controller got " + requests);
        assertEquals(Thread.State.TIMED_WAITING, writerState, "the write did not wait for its revision");
        NetworkContents contents = networkCopy.findReadableContents();
        StateRevision batchRevision = new StateRevision(batch.getHistoryId(), batch.getRevision());
        boolean copyHeldTheRevision = contents != null && contents.includes(batchRevision);
        assertFalse(copyHeldTheRevision, "the copy held the revision before its batch came");
        receive("batch", batch);
    }

    @Override
    public void close() throws IOException {
        subscriber.close();
        controllerHttp.close();
    }

    // Also returns once the writer ended, so a write that does not wait fails the caller's assertion instead of
    // spinning forever.
    private Thread.State awaitWriteSentAndWriterSleepingOrDone(Thread writer, String writeRoute) throws InterruptedException {
        long deadline = System.nanoTime() + Duration.ofSeconds(5).toNanos();
        while (System.nanoTime() < deadline) {
            // The route first, so the state is read after the write was sent.
            boolean writeSent = requests.stream().anyMatch(request -> routeOf(request).equals(writeRoute));
            Thread.State writerState = writer.getState();
            boolean sleeping = writerState == Thread.State.TIMED_WAITING;
            if (writerState == Thread.State.TERMINATED || (writeSent && sleeping)) {
                return writerState;
            }
            Thread.sleep(1);
        }
        throw new AssertionError("Timed out waiting for " + writeRoute + " and its revision wait");
    }

    private static String routeOf(RecordedRequest request) {
        return request.getMethod() + " " + request.getRequestUrl().encodedPath();
    }

    private MockResponse respondTo(RecordedRequest request) {
        requests.add(request);
        String route = routeOf(request);
        if (route.equals(SNAPSHOT_LOAD)) {
            Buffer snapshotBody = new Buffer().write(snapshot.toByteArray());
            return new MockResponse().setBody(snapshotBody);
        }
        String list = listResponses.get(route);
        if (list != null) {
            return jsonResponse(list);
        }
        if (route.equals("DELETE /v0/blueprints")) {
            return jsonResponse("{}").setResponseCode(400);
        }
        if (writeResponse == null || request.getMethod().equals("GET")) {
            return new MockResponse().setResponseCode(500);
        }
        MockResponse response = jsonResponse(writeResponse);
        if (sendRevision) {
            response.setHeader("X-Sc-State-History", "1");
            response.setHeader("X-Sc-State-Revision", "6");
        }
        return response;
    }

    private static MockResponse jsonResponse(String body) {
        return new MockResponse().setHeader("Content-Type", "application/json").setBody(body);
    }
}
