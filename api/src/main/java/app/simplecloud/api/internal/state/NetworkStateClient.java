package app.simplecloud.api.internal.state;

import app.simplecloud.api.CloudApiOptions;
import app.simplecloud.api.cache.EntityCacheConfig;
import app.simplecloud.api.cache.EntityType;
import app.simplecloud.api.cache.QueryCache;
import app.simplecloud.api.web.ApiClient;
import app.simplecloud.api.web.ApiException;
import build.buf.gen.simplecloud.controller.v2.NetworkState;
import build.buf.gen.simplecloud.controller.v2.StateBatch;
import build.buf.gen.simplecloud.controller.v2.StatePulse;
import com.google.protobuf.InvalidProtocolBufferException;
import io.nats.client.Connection;
import io.nats.client.Dispatcher;
import io.nats.client.Message;
import okhttp3.Call;
import okhttp3.Response;

import java.io.IOException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.LongSupplier;
import java.util.logging.Level;
import java.util.logging.Logger;

public final class NetworkStateClient implements AutoCloseable {
    private static final Logger LOGGER = Logger.getLogger(NetworkStateClient.class.getName());
    private static final String HISTORY = "X-SC-State-History";
    private static final String REVISION = "X-SC-State-Revision";

    private final StateSync sync = new StateSync();
    private final CloudApiOptions options;
    private final ApiClient http;
    private final Connection connection;
    private final LongSupplier interruptions;
    private volatile Call snapshot;
    private volatile boolean closed;

    public NetworkStateClient(CloudApiOptions options, ApiClient http, Connection connection, LongSupplier interruptions) {
        this.options = options;
        this.http = http;
        this.connection = connection;
        this.interruptions = interruptions;
    }

    public void start(QueryCache cache) {
        if (!options.getCacheConfig().isEnabled()) return;
        http.setHttpClient(http.getHttpClient().newBuilder().addInterceptor(chain -> {
            Response response = chain.proceed(chain.request());
            if (response.isSuccessful() && !chain.request().method().equals("GET")) {
                sync.observe(response.header(HISTORY), response.header(REVISION));
            }
            return response;
        }).build());

        // The instance connection owns the dispatcher. Subscribe to batches before the first pulse
        // can trigger a load, so changes during the request wait behind it on this dispatcher.
        Dispatcher dispatcher = connection.createDispatcher(null);
        String prefix = options.getNetworkId() + ".state.v1.";
        dispatcher.subscribe(prefix + "batch", this::onBatch);
        dispatcher.subscribe(prefix + "pulse", message -> onPulse(message, cache));
    }

    private void onBatch(Message message) {
        try {
            sync.batch(StateBatch.parseFrom(message.getData()));
        } catch (IOException | RuntimeException e) {
            unreadable(e);
        }
    }

    private void onPulse(Message message, QueryCache cache) {
        try {
            StatePulse pulse = StatePulse.parseFrom(message.getData());
            if (sync.enabled() && !StateSync.keepsCopy(pulse)) {
                // Clear entries left from before synchronization before re-enabling the query cache.
                cache.invalidateByType(EntityType.SERVER);
                cache.invalidateByType(EntityType.GROUP);
                cache.invalidateByType(EntityType.PERSISTENT_SERVER);
            }
            String reason = sync.pulse(pulse, System.nanoTime(), interruptions.getAsLong());
            if (reason != null) load(pulse, reason);
        } catch (IOException | RuntimeException e) {
            unreadable(e);
        }
    }

    public void beforeEvent(Message message) {
        var headers = message.getHeaders();
        if (headers == null) {
            sync.observe(null, null);
        } else {
            sync.observe(headers.getFirst(HISTORY), headers.getFirst(REVISION));
        }
    }

    boolean enabled() {
        return sync.enabled();
    }

    NetworkView current(EntityType type) {
        EntityCacheConfig config = options.getCacheConfig().getEntityConfigs().get(type);
        if (config != null && !config.isEnabled()) return null;
        if (closed || connection.getStatus() != Connection.Status.CONNECTED) return null;
        NetworkCopy copy = sync.readable(System.nanoTime(), interruptions.getAsLong());
        return copy == null ? null : new NetworkView(options.getNetworkId(), copy);
    }

    private void load(StatePulse pulse, String reason) {
        Map<String, String> headers = new HashMap<>();
        headers.put("X-Network-ID", options.getNetworkId());
        headers.put("X-SC-State-Load-Reason", reason);
        headers.put("Accept", "application/x-protobuf");
        try {
            Call call = http.buildCall(options.getControllerUrl().replaceFirst("/$", ""), "/v0/network-state", "GET",
                    List.of(), List.of(), null, headers, Map.of(), Map.of(), new String[]{"NetworkCredential"}, null);
            snapshot = call;
            if (closed) return;
            try (Response response = call.execute()) {
                if (!response.isSuccessful()) throw new IOException("HTTP " + response.code());
                NetworkState state = NetworkState.parseFrom(response.body().bytes());
                sync.loaded(pulse, NetworkCopy.from(state));
            }
        } catch (InvalidProtocolBufferException e) {
            unreadable(e);
        } catch (ApiException | IOException e) {
            if (!closed) LOGGER.log(Level.FINE, "Could not load network state, using HTTP", e);
        } finally {
            snapshot = null;
        }
    }

    private void unreadable(Exception error) {
        sync.invalidate("unreadable");
        LOGGER.log(Level.FINE, "Unreadable network state, using HTTP", error);
    }

    @Override
    public void close() {
        closed = true;
        Call call = snapshot;
        if (call != null) call.cancel();
    }
}
