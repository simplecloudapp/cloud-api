package app.simplecloud.api.internal.networkcopy;

import app.simplecloud.api.internal.nats.FakeNatsConnection;
import build.buf.gen.simplecloud.controller.v2.NetworkState;
import build.buf.gen.simplecloud.controller.v2.StateBatch;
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
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Function;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * A local controller and a started network copy synchronizer, for the tests of the API classes that read from the
 * copy. The synchronizer gets its messages through a fake NATS connection and loads the copy from this controller,
 * which also answers the HTTP reads and writes of the API.
 */
public final class LocalControllerWithCopy implements Closeable {

    private static final String SNAPSHOT_LOAD = "GET /v0/network-state";

    private final String networkId;
    private final Supplier<NetworkState> snapshot;
    private final Function<String, MockResponse> respondToApiRoute;
    private final List<RecordedRequest> requests = new CopyOnWriteArrayList<>();
    private final MockWebServer controllerHttp = new MockWebServer();
    private final FakeNatsConnection natsConnection = FakeNatsConnection.withoutRequests();
    private final NetworkCopySynchronizer synchronizer;

    /**
     * Answers {@code GET /v0/network-state} with the snapshot and every other route, given as "METHOD /path", with
     * {@code respondToApiRoute}.
     */
    public LocalControllerWithCopy(String networkId,
                                   Supplier<NetworkState> snapshot,
                                   Function<String, MockResponse> respondToApiRoute) throws IOException {
        this.networkId = networkId;
        this.snapshot = snapshot;
        this.respondToApiRoute = respondToApiRoute;
        controllerHttp.setDispatcher(new Dispatcher() {
            @Override
            public MockResponse dispatch(RecordedRequest request) {
                return respondTo(request);
            }
        });
        controllerHttp.start();
        // No pause before a load, so a test that loses the copy does not wait for the next one.
        LoadPause noLoadPause = duration -> {
        };
        synchronizer = new NetworkCopySynchronizer(
                new OkHttpClient(), getControllerUrl(), networkId, "network-password", System::nanoTime, new Random(), noLoadPause, NetworkCopySynchronizer.REVISION_WAIT_LIMIT);
        synchronizer.start(natsConnection.connection());
    }

    public String getControllerUrl() {
        return "http://" + controllerHttp.getHostName() + ":" + controllerHttp.getPort();
    }

    public NetworkCopySynchronizer getSynchronizer() {
        return synchronizer;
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
        NetworkContents contents = synchronizer.findAnsweringContents();
        boolean copyHeldTheRevision = contents != null && contents.revision() >= batch.getRevision();
        assertFalse(copyHeldTheRevision, "the copy held the revision before its batch came");
        receive("batch", batch);
    }

    @Override
    public void close() throws IOException {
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
            Buffer snapshotBody = new Buffer().write(snapshot.get().toByteArray());
            return new MockResponse().setBody(snapshotBody);
        }
        return respondToApiRoute.apply(route);
    }
}
