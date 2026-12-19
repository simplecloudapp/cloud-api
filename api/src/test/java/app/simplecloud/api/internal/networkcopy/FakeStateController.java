package app.simplecloud.api.internal.networkcopy;

import app.simplecloud.api.internal.nats.FakeNatsConnection;
import build.buf.gen.simplecloud.controller.v2.NetworkState;
import build.buf.gen.simplecloud.controller.v2.StateBatch;
import build.buf.gen.simplecloud.controller.v2.StatePulse;
import io.nats.client.impl.NatsMessage;

import java.io.IOException;
import java.time.Duration;
import java.util.Optional;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

/**
 * Plays the Controller's part of the network state protocol in tests. It publishes batches and pulses through a
 * fake broker, and it answers each snapshot load the way the test says, whenever the test says it. A load waits
 * until then.
 */
public final class FakeStateController implements NetworkStateLoader {

    public static final String NETWORK_ID = "network-under-test";

    private static final Duration WAIT_LIMIT = Duration.ofSeconds(10);

    private final FakeNatsConnection broker = FakeNatsConnection.withoutRequests();
    private final BlockingQueue<LoadAnswer> answers = new LinkedBlockingQueue<>();
    private final BlockingQueue<LoadRequest> loadRequests = new LinkedBlockingQueue<>();

    /**
     * Starts a synchronizer with the {@link TestTimings}, for tests outside this package.
     */
    public NatsNetworkCopySynchronizer startSynchronizer() {
        return startSynchronizer(new TestTimings().build());
    }

    NatsNetworkCopySynchronizer startSynchronizer(NetworkCopyTimings timings) {
        NatsNetworkCopySynchronizer synchronizer =
                new NatsNetworkCopySynchronizer(NETWORK_ID, broker.connection(), this, timings);
        synchronizer.start();
        return synchronizer;
    }

    public FakeNatsConnection broker() {
        return broker;
    }

    public void answerLoad(NetworkState snapshot) {
        byte[] body = snapshot.toByteArray();
        answers.add(() -> Optional.of(StateMessages.readSnapshot(body)));
    }

    public void answerLoadWithCopiesOff() {
        answers.add(Optional::empty);
    }

    public void failLoad() {
        answers.add(() -> {
            throw new IOException("The fake Controller failed the load");
        });
    }

    public void refuseLoad() {
        answers.add(() -> {
            throw new LoadRefusedException("HTTP 403");
        });
    }

    public void publishBatch(StateBatch batch) {
        deliver(NETWORK_ID + ".state.v1.batch", batch.toByteArray());
    }

    public void publishPulse(StatePulse pulse) {
        deliver(NETWORK_ID + ".state.v1.pulse", pulse.toByteArray());
    }

    void publishUnreadableBatch() {
        // An invalid protobuf tag.
        deliver(NETWORK_ID + ".state.v1.batch", new byte[]{(byte) 0xff, 0x01});
    }

    /**
     * Waits until the synchronizer asks for a snapshot, and returns why it asks.
     */
    LoadReason awaitLoad() throws InterruptedException {
        return awaitLoadRequest().reason();
    }

    LoadRequest awaitLoadRequest() throws InterruptedException {
        LoadRequest request = loadRequests.poll(WAIT_LIMIT.toMillis(), TimeUnit.MILLISECONDS);
        if (request == null) {
            throw new AssertionError("The synchronizer asked for no snapshot within " + WAIT_LIMIT);
        }
        return request;
    }

    void assertNoLoadWithin(Duration duration) throws InterruptedException {
        LoadRequest request = loadRequests.poll(duration.toMillis(), TimeUnit.MILLISECONDS);
        if (request != null) {
            throw new AssertionError("The synchronizer asked for a snapshot with reason " + request.reason());
        }
    }

    @Override
    public Optional<Snapshot> load(LoadReason reason) throws IOException {
        loadRequests.add(new LoadRequest(reason, System.nanoTime()));
        LoadAnswer answer;
        try {
            answer = answers.poll(WAIT_LIMIT.toMillis(), TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("Interrupted while waiting for the test to answer the load", e);
        }
        if (answer == null) {
            throw new IOException("The test did not answer the load within " + WAIT_LIMIT);
        }
        return answer.give();
    }

    private void deliver(String subject, byte[] data) {
        try {
            broker.deliver(subject, NatsMessage.builder().subject(subject).data(data).build());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new AssertionError(e);
        }
    }

    /**
     * @param requestNanos when the synchronizer asked, in {@link System#nanoTime()}
     */
    record LoadRequest(LoadReason reason, long requestNanos) {
    }

    private interface LoadAnswer {
        Optional<Snapshot> give() throws IOException;
    }
}
