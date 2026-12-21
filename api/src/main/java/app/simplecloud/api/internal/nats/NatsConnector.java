package app.simplecloud.api.internal.nats;

import io.nats.client.Connection;
import io.nats.client.Nats;
import io.nats.client.Options;

import java.io.IOException;

final class NatsConnector {

    private final String natsUrl;
    private final String networkId;
    private final String networkSecret;
    private final NatsThreads natsThreads;
    private final SimpleCloudNatsListener listener = new SimpleCloudNatsListener();

    NatsConnector(String natsUrl, String networkId, String networkSecret, NatsThreads natsThreads) {
        this.natsUrl = natsUrl;
        this.networkId = networkId;
        this.networkSecret = networkSecret;
        this.natsThreads = natsThreads;
    }

    Connection connect() throws IOException, InterruptedException {
        return Nats.connect(createOptions());
    }

    Options createOptions() {
        Options.Builder options = Options.builder()
                .server(natsUrl)
                .userInfo(networkId, networkSecret)
                .inboxPrefix(networkId + "._INBOX")
                .maxReconnects(-1)
                .errorListener(listener)
                .connectionListener(listener);
        natsThreads.applyTo(options);
        return options.build();
    }
}
