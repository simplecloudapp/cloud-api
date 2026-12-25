package app.simplecloud.api.internal.nats;

import io.nats.client.Message;
import org.jetbrains.annotations.Nullable;

import java.time.Duration;
import java.util.concurrent.TimeoutException;

/** One CloudApi client's access to NATS across connection replacements. Ends when the client closes. */
public interface NatsClient {
    boolean isConnected();

    /** Returns null while there is no connection. */
    @Nullable NatsSession findSession();

    /** Waits for a connection, and until the server knows all subscriptions made so far. */
    void awaitSubscriptions() throws InterruptedException, TimeoutException;

    void publish(String subject, byte[] data);

    /** Returns null when no answer arrives in time. */
    @Nullable Message request(String subject, byte[] data, Duration timeout) throws InterruptedException;

    NatsDispatcher openDispatcher();
}
