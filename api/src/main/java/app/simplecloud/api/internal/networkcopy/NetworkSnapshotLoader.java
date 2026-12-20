package app.simplecloud.api.internal.networkcopy;

import build.buf.gen.simplecloud.controller.v2.NetworkState;
import build.buf.gen.simplecloud.controller.v2.StateCopyMode;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.net.HttpURLConnection;
import java.time.Duration;
import java.util.Locale;

public final class NetworkSnapshotLoader {
    private static final Duration LOAD_TIME_LIMIT = Duration.ofSeconds(10);
    private static final String LOAD_REASON_HEADER = "X-SC-State-Load-Reason";

    private final OkHttpClient httpClient;
    private final Request snapshotRequest;
    private final String networkId;

    public NetworkSnapshotLoader(
            OkHttpClient httpClient,
            String controllerUrl,
            String networkId,
            String networkSecret
    ) {
        this.httpClient = httpClient.newBuilder().callTimeout(LOAD_TIME_LIMIT).build();
        this.snapshotRequest = new Request.Builder()
                .url(controllerUrl + "/v0/network-state")
                .header("X-Network-ID", networkId)
                .header("X-Network-Credential", networkSecret)
                .header("Accept", "application/x-protobuf")
                .build();
        // Lower case, as the controller writes it in its lists.
        this.networkId = networkId.toLowerCase(Locale.ROOT);
    }

    record Snapshot(StateCopyMode mode, IndexedNetworkState state) {}

    @Nullable Snapshot loadIfEnabled(LoadReason reason) throws IOException, SnapshotRefusedException {
        Request request = snapshotRequest.newBuilder()
                .header(LOAD_REASON_HEADER, reason.getHeaderValue())
                .build();
        try (Response response = httpClient.newCall(request).execute()) {
            if (response.code() == HttpURLConnection.HTTP_FORBIDDEN) {
                throw new SnapshotRefusedException();
            }
            if (response.code() == HttpURLConnection.HTTP_NO_CONTENT) {
                return null;
            }
            if (response.code() != HttpURLConnection.HTTP_OK) {
                throw new IOException("GET /v0/network-state answered " + response.code());
            }
            return readSnapshot(response);
        }
    }

    private Snapshot readSnapshot(Response response) throws IOException {
        NetworkState snapshot = NetworkState.parseFrom(response.body().byteStream());
        StateCopyMode mode = snapshot.getCopyMode();
        if (mode != StateCopyMode.STATE_COPY_MODE_SYNC && mode != StateCopyMode.STATE_COPY_MODE_ANSWER) {
            throw new IOException("Network snapshot has no valid copy mode");
        }
        return new Snapshot(mode, IndexedNetworkState.createFromSnapshot(snapshot, networkId));
    }

    static final class SnapshotRefusedException extends Exception {
    }
}
