package app.simplecloud.api.internal.networkstate;

import app.simplecloud.api.web.ApiClient;
import app.simplecloud.api.web.ApiException;
import app.simplecloud.api.web.apis.NetworkStateApi;
import build.buf.gen.simplecloud.controller.v2.NetworkState;
import okhttp3.Response;
import okhttp3.ResponseBody;

import java.io.IOException;

/**
 * Loads the network state with {@code GET /v0/network-state}, which answers with a protobuf
 * {@link NetworkState}.
 */
public final class HttpSnapshotLoader implements SnapshotLoader {

    private final NetworkStateApi networkStateApi;
    private final String networkId;

    public HttpSnapshotLoader(ApiClient apiClient, String controllerUrl, String networkId) {
        this.networkStateApi = new NetworkStateApi(apiClient);
        this.networkStateApi.setCustomBaseUrl(controllerUrl);
        this.networkId = networkId;
    }

    @Override
    public NetworkState loadSnapshot(LoadReason reason) throws IOException {
        try (Response response = buildCall(reason).execute()) {
            ResponseBody body = response.body();
            if (!response.isSuccessful()) {
                throw new IOException("Loading the network state failed with HTTP " + response.code()
                        + ": " + body.string());
            }
            return NetworkState.parseFrom(body.byteStream());
        }
    }

    private okhttp3.Call buildCall(LoadReason reason) throws IOException {
        try {
            return networkStateApi.getNetworkStateCall(networkId, reason.headerValue(), null);
        } catch (ApiException e) {
            throw new IOException("Building the network state request failed", e);
        }
    }
}
