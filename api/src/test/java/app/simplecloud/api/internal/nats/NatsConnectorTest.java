package app.simplecloud.api.internal.nats;

import app.simplecloud.api.internal.CloudApiVersion;
import io.nats.client.Options;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class NatsConnectorTest {

    @Test
    void theConnectionNameTellsTheVersion() {
        NatsConnector connector = new NatsConnector("nats://localhost:4222", "network", "secret");

        Options options = connector.createOptions(new NatsErrorListener());

        String nameOutsideAServer = "cloud-api/" + CloudApiVersion.CURRENT + "/";
        assertEquals(nameOutsideAServer, options.getConnectionName());
        connector.shutdown();
    }
}
