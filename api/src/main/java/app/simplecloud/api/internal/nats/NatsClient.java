package app.simplecloud.api.internal.nats;

import io.nats.client.Message;

import java.time.Duration;

/** One CloudApi client's access to NATS across broker replacements. Ends when the client closes. */
public interface NatsClient {
    boolean isConnected();

    void publish(String subject, byte[] data);

    Message request(String subject, byte[] data, Duration timeout) throws InterruptedException;

    NatsDispatcher openDispatcher();
}
