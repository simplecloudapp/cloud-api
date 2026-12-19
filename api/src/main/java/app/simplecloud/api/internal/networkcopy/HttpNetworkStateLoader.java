package app.simplecloud.api.internal.networkcopy;

import okhttp3.Call;
import okhttp3.HttpUrl;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import okhttp3.ResponseBody;

import java.io.IOException;
import java.time.Duration;
import java.util.Optional;
import java.util.concurrent.TimeUnit;

/**
 * Loads the network state with {@code GET /v0/network-state} as protobuf. The generated client speaks JSON only, so
 * this class builds the request itself.
 */
final class HttpNetworkStateLoader implements NetworkStateLoader {

    private static final Duration LOAD_TIMEOUT = Duration.ofSeconds(10);
    private static final String PROTOBUF = "application/x-protobuf";

    private final OkHttpClient httpClient;
    private final HttpUrl networkStateUrl;
    private final String networkId;
    private final String networkSecret;

    HttpNetworkStateLoader(OkHttpClient httpClient, String controllerUrl, String networkId, String networkSecret) {
        this.httpClient = httpClient;
        this.networkStateUrl = HttpUrl.get(controllerUrl).newBuilder().addPathSegments("v0/network-state").build();
        this.networkId = networkId;
        this.networkSecret = networkSecret;
    }

    @Override
    public Optional<Snapshot> load(LoadReason reason) throws IOException {
        Call call = httpClient.newCall(createRequest(reason));
        call.timeout().timeout(LOAD_TIMEOUT.toMillis(), TimeUnit.MILLISECONDS);
        try (Response response = call.execute()) {
            return readSnapshot(response);
        }
    }

    private Request createRequest(LoadReason reason) {
        return new Request.Builder()
                .url(networkStateUrl)
                .header("Accept", PROTOBUF)
                .header("X-Network-ID", networkId)
                .header("X-Network-Credential", networkSecret)
                .header("X-SC-State-Load-Reason", reason.headerValue())
                .get()
                .build();
    }

    private static Optional<Snapshot> readSnapshot(Response response) throws IOException {
        int status = response.code();
        if (status == 204) {
            return Optional.empty();
        }
        if (status == 401 || status == 403) {
            throw new LoadRefusedException("HTTP " + status);
        }
        if (status != 200) {
            throw new IOException("The Controller answered the network state request with HTTP " + status);
        }
        ResponseBody body = response.body();
        return Optional.of(StateMessages.readSnapshot(body.bytes()));
    }
}
