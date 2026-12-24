package app.simplecloud.api.internal.networkcopy;

import app.simplecloud.api.internal.nats.FakeNatsClient;
import build.buf.gen.simplecloud.controller.v2.NetworkState;
import build.buf.gen.simplecloud.controller.v2.StateBatch;
import build.buf.gen.simplecloud.controller.v2.StateCopyMode;
import build.buf.gen.simplecloud.controller.v2.StatePulse;
import okhttp3.OkHttpClient;
import okhttp3.mockwebserver.MockResponse;
import okhttp3.mockwebserver.MockWebServer;
import okhttp3.mockwebserver.RecordedRequest;
import okio.Buffer;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

/** A network copy and its synchronizer. The test plays the controller and moves the clock. */
final class SynchronizedNetwork implements AutoCloseable {

    static final long HISTORY = 1;

    final FakeNatsClient natsClient = FakeNatsClient.withoutRequests();
    final MockWebServer controller = new MockWebServer();
    final NetworkCopy copy;
    private final String subjectPrefix;
    private long nowNanos;
    private int takenRequestCount;

    SynchronizedNetwork() throws IOException {
        this("network");
    }

    SynchronizedNetwork(String networkId) throws IOException {
        controller.start();
        subjectPrefix = networkId.toLowerCase() + ".state.v1.";
        copy = new NetworkCopy(natsClient, () -> nowNanos);
        String controllerUrl = "http://" + controller.getHostName() + ":" + controller.getPort();
        SnapshotLoader loader = new SnapshotLoader(new OkHttpClient(), controllerUrl, networkId, "secret");
        new NetworkCopySynchronizer(copy, natsClient, loader, networkId, Duration.ZERO, () -> nowNanos).start();
    }

    static NetworkState.Builder createSnapshot(long revision) {
        return NetworkState.newBuilder()
                .setHistoryId(HISTORY)
                .setRevision(revision)
                .setCopyMode(StateCopyMode.STATE_COPY_MODE_ANSWER);
    }

    static StatePulse.Builder createPulse(long revision) {
        return StatePulse.newBuilder()
                .setHistoryId(HISTORY)
                .setRevision(revision)
                .setCopyMode(StateCopyMode.STATE_COPY_MODE_ANSWER);
    }

    static StateBatch.Builder createBatch(long baseRevision, long revision) {
        return StateBatch.newBuilder()
                .setHistoryId(HISTORY)
                .setBaseRevision(baseRevision)
                .setRevision(revision);
    }

    /** Loads the snapshot through a pulse, as after a start. */
    void load(NetworkState.Builder snapshot) throws InterruptedException {
        answerNextLoad(snapshot);
        receive(createPulse(snapshot.getRevision()));
    }

    void answerNextLoad(NetworkState.Builder snapshot) {
        controller.enqueue(createResponse(snapshot));
    }

    static MockResponse createResponse(NetworkState.Builder snapshot) {
        return new MockResponse().setBody(new Buffer().write(snapshot.build().toByteArray()));
    }

    void receive(StatePulse.Builder pulse) throws InterruptedException {
        natsClient.deliver(subjectPrefix + "pulse", FakeNatsClient.reply(pulse.build().toByteArray()));
    }

    void receive(StateBatch.Builder batch) throws InterruptedException {
        receiveBatch(batch.build().toByteArray());
    }

    void receiveBatch(byte[] data) throws InterruptedException {
        natsClient.deliver(subjectPrefix + "batch", FakeNatsClient.reply(data));
    }

    void advance(Duration duration) {
        nowNanos += duration.toNanos();
    }

    /** Returns null when reads go to the controller. */
    @Nullable Long findReadableRevision() {
        NetworkContents contents = copy.findReadableContents();
        return contents != null ? contents.getRevision().number() : null;
    }

    /** Returns the reasons that the copy gave for its loads until now. */
    List<String> takeLoadReasons() throws InterruptedException {
        List<String> reasons = new ArrayList<>();
        int loads = controller.getRequestCount() - takenRequestCount;
        for (int i = 0; i < loads; i++) {
            reasons.add(takeLoad().getHeader("X-SC-State-Load-Reason"));
        }
        return reasons;
    }

    RecordedRequest takeLoad() throws InterruptedException {
        takenRequestCount++;
        return controller.takeRequest();
    }

    @Override
    public void close() throws IOException {
        controller.close();
    }
}
