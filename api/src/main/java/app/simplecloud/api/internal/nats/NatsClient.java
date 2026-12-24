package app.simplecloud.api.internal.nats;

import io.nats.client.Message;
import org.jetbrains.annotations.Nullable;

import java.time.Duration;

/** One CloudApi client's access to NATS across connection replacements. Ends when the client closes. */
public interface NatsClient {
    boolean isConnected();

    void publish(String subject, byte[] data);

    /** Returns null when no answer arrives in time. */
    @Nullable Message request(String subject, byte[] data, Duration timeout) throws InterruptedException;

    NatsDispatcher openDispatcher();
}
