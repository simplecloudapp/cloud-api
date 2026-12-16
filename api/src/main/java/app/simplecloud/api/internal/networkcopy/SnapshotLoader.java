package app.simplecloud.api.internal.networkcopy;

import build.buf.gen.simplecloud.controller.v2.NetworkState;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;

import java.io.IOException;
import java.net.HttpURLConnection;
import java.time.Duration;
import java.util.Locale;

final class SnapshotLoader {
    private static final Duration LOAD_TIME_LIMIT = Duration.ofSeconds(10);
    private static final String LOAD_REASON_HEADER = "X-SC-State-Load-Reason";

    private final OkHttpClient httpClient;
    private final Request snapshotRequest;
    private final String networkId;

    SnapshotLoader(OkHttpClient httpClient,
                   String controllerUrl,
                   String networkId,
                   String networkSecret) {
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

    NetworkCopy loadCopy(LoadReason loadReason) throws IOException, SnapshotRefusedException {
        Request request = snapshotRequest.newBuilder()
                .header(LOAD_REASON_HEADER, loadReason.getHeaderValue())
                .build();
        try (Response response = httpClient.newCall(request).execute()) {
            if (response.code() == HttpURLConnection.HTTP_FORBIDDEN) {
                throw new SnapshotRefusedException();
            }
            if (!response.isSuccessful()) {
                throw new IOException("GET /v0/network-state answered " + response.code());
            }
            NetworkState snapshot = NetworkState.parseFrom(response.body().byteStream());
            return NetworkCopy.createFromSnapshot(snapshot, networkId);
        }
    }

    static final class SnapshotRefusedException extends Exception {
    }
}
