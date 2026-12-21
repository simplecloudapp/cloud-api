package app.simplecloud.api.internal;

import app.simplecloud.api.CloudApi;
import app.simplecloud.api.CloudApiOptions;
import app.simplecloud.api.internal.nats.NatsClient;

import java.util.concurrent.Executor;

/** Platform integrations run their tasks and subscriptions within the API client's lifetime. */
public final class PlatformClient implements AutoCloseable {

    private final CloudApi api;
    private final ClientResources resources;

    public static PlatformClient open(CloudApiOptions options) {
        ClientResources resources = ClientResources.open(options);
        CloudApi api = new CloudApiImpl(options, resources);
        return new PlatformClient(api, resources);
    }

    private PlatformClient(CloudApi api, ClientResources resources) {
        this.api = api;
        this.resources = resources;
    }

    public CloudApi getApi() {
        return api;
    }

    public NatsClient getNatsClient() {
        return resources.getNatsClient();
    }

    public Executor getExecutor() {
        return resources.getExecutor();
    }

    @Override
    public void close() {
        api.close();
    }
}
