package app.simplecloud.api.internal.networkcopy;

import build.buf.gen.simplecloud.controller.v2.NetworkState;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.net.HttpURLConnection;
import java.time.Duration;

/** Loads the whole network from the controller. */
public final class SnapshotLoader {

    private static final Duration TIMEOUT = Duration.ofSeconds(10);

    private final OkHttpClient httpClient;
    private final String controllerUrl;
    private final String networkId;
    private final String networkSecret;

    public SnapshotLoader(OkHttpClient httpClient, String controllerUrl, String networkId, String networkSecret) {
        this.httpClient = httpClient.newBuilder().callTimeout(TIMEOUT).build();
        this.controllerUrl = controllerUrl;
        this.networkId = networkId;
        this.networkSecret = networkSecret;
    }

    /** Returns null when the controller has switched copies off for the network. */
    @Nullable NetworkState load(LoadReason reason) throws IOException, InterruptedException {
        Request request = new Request.Builder()
                .url(controllerUrl + "/v0/network-state")
                .header("X-Network-ID", networkId)
                .header("X-Network-Credential", networkSecret)
                .header("Accept", "application/x-protobuf")
                .header("X-SC-State-Load-Reason", reason.getHeaderValue())
                .build();
        try (Response response = httpClient.newCall(request).execute()) {
            if (response.code() == HttpURLConnection.HTTP_NO_CONTENT) {
                return null;
            }
            if (response.code() != HttpURLConnection.HTTP_OK) {
                throw new IOException("the controller answered " + response.code());
            }
            return NetworkState.parseFrom(response.body().byteStream());
        } catch (IOException failure) {
            // OkHttp reports an interrupt like a failed request.
            if (Thread.interrupted()) {
                throw new InterruptedException("interrupted while loading the network");
            }
            throw failure;
        }
    }
}
