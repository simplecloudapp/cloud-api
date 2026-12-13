package app.simplecloud.api.internal.networkcopy;

import build.buf.gen.simplecloud.controller.v2.NetworkState;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;

import java.io.IOException;
import java.io.InterruptedIOException;
import java.net.HttpURLConnection;
import java.time.Duration;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicLong;
import java.util.random.RandomGenerator;

final class SnapshotLoader {
    private static final Duration LOAD_TIME_LIMIT = Duration.ofSeconds(10);
    private static final Duration LONGEST_LOAD_PAUSE = Duration.ofSeconds(3);
    private static final String LOAD_REASON_HEADER = "X-SC-State-Load-Reason";

    private final OkHttpClient httpClient;
    private final Request snapshotRequest;
    private final String networkId;
    private final RandomGenerator random;
    private final LoadPause loadPause;
    private final AtomicLong loadsBegun = new AtomicLong();

    SnapshotLoader(OkHttpClient httpClient,
                   String controllerUrl,
                   String networkId,
                   String networkSecret,
                   RandomGenerator random,
                   LoadPause loadPause) {
        this.httpClient = httpClient.newBuilder().callTimeout(LOAD_TIME_LIMIT).build();
        this.snapshotRequest = new Request.Builder()
                .url(controllerUrl + "/v0/network-state")
                .header("X-Network-ID", networkId)
                .header("X-Network-Credential", networkSecret)
                .header("Accept", "application/x-protobuf")
                .build();
        // Lower case, as the controller writes it in its lists.
        this.networkId = networkId.toLowerCase(Locale.ROOT);
        this.random = random;
        this.loadPause = loadPause;
    }

    NetworkCopy loadCopy(LoadReason loadReason) throws IOException, SnapshotRefusedException {
        // Clients can lose their copies together. First loads and periodic refreshes are already spread out.
        if (loadsBegun.get() > 0 && loadReason != LoadReason.REFRESH) {
            pause();
        }
        Request request = snapshotRequest.newBuilder()
                .header(LOAD_REASON_HEADER, loadReason.getHeaderValue())
                .build();
        // Writes during the pause must count as earlier than this request.
        long loadNumber = loadsBegun.incrementAndGet();
        try (Response response = httpClient.newCall(request).execute()) {
            if (response.code() == HttpURLConnection.HTTP_FORBIDDEN) {
                throw new SnapshotRefusedException();
            }
            if (!response.isSuccessful()) {
                throw new IOException("GET /v0/network-state answered " + response.code());
            }
            NetworkState snapshot = NetworkState.parseFrom(response.body().bytes());
            return NetworkCopy.createFromSnapshot(snapshot, networkId, loadNumber);
        }
    }

    long countLoadsBegun() {
        return loadsBegun.get();
    }

    private void pause() throws InterruptedIOException {
        Duration pause = Duration.ofNanos(random.nextLong(LONGEST_LOAD_PAUSE.toNanos()));
        try {
            loadPause.pauseFor(pause);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new InterruptedIOException("the pause before the network state load was interrupted");
        }
    }

    static final class SnapshotRefusedException extends Exception {
    }
}
