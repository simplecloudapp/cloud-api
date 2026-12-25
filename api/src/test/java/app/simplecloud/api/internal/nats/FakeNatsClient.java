package app.simplecloud.api.internal.nats;

import app.simplecloud.api.event.Subscription;
import io.nats.client.Message;
import io.nats.client.MessageHandler;
import io.nats.client.impl.NatsMessage;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeoutException;

/**
 * A NATS client for tests. Requests are answered by a handler, subscriptions and publishes are recorded.
 */
public final class FakeNatsClient implements NatsClient {

    @FunctionalInterface
    public interface RequestHandler {
        Message request(String subject, byte[] data, Duration timeout) throws Exception;
    }

    private final RequestHandler requestHandler;
    private final List<FakeDispatcher> dispatchers = new CopyOnWriteArrayList<>();
    private final List<Message> published = new CopyOnWriteArrayList<>();
    private boolean connected = true;
    private long reconnects;
    private Throwable publishFailure;

    private FakeNatsClient(RequestHandler requestHandler) {
        this.requestHandler = requestHandler;
    }

    public static FakeNatsClient answering(RequestHandler requestHandler) {
        return new FakeNatsClient(requestHandler);
    }

    public static FakeNatsClient withoutRequests() {
        return new FakeNatsClient((subject, data, timeout) -> {
            throw new AssertionError("Unexpected request on " + subject);
        });
    }

    public static Message reply(byte[] data) {
        return NatsMessage.builder().subject("reply").data(data).build();
    }

    public void disconnect() {
        connected = false;
    }

    @Override
    public boolean isConnected() {
        return connected;
    }

    /** Connects again after an interruption, in which messages can have been lost. */
    public void reconnect() {
        connected = true;
        reconnects++;
    }

    @Override
    public NatsSession findSession() {
        return connected ? new NatsSession(null, reconnects) : null;
    }

    /** Fails, so that a network copy loads only when the test sends a pulse. */
    @Override
    public void awaitSubscriptions() throws TimeoutException {
        throw new TimeoutException("the test has no broker");
    }

    public void failPublishWith(RuntimeException failure) {
        publishFailure = failure;
    }

    public void failPublishWith(Error failure) {
        publishFailure = failure;
    }

    @Override
    public void publish(String subject, byte[] data) {
        if (publishFailure instanceof RuntimeException exception) {
            throw exception;
        }
        if (publishFailure instanceof Error error) {
            throw error;
        }
        published.add(NatsMessage.builder().subject(subject).data(data).build());
    }

    public List<Message> published() {
        return published;
    }

    @Override
    public Message request(String subject, byte[] data, Duration timeout) throws InterruptedException {
        try {
            return requestHandler.request(subject, data, timeout);
        } catch (InterruptedException | RuntimeException e) {
            throw e;
        } catch (Exception e) {
            throw new AssertionError("Failed to handle request on " + subject, e);
        }
    }

    @Override
    public NatsDispatcher openDispatcher() {
        FakeDispatcher dispatcher = new FakeDispatcher();
        dispatchers.add(dispatcher);
        return dispatcher;
    }

    public void deliver(String subscribedSubject, Message message) throws InterruptedException {
        boolean delivered = false;
        for (FakeDispatcher dispatcher : dispatchers) {
            MessageHandler handler = dispatcher.subscriptions.get(subscribedSubject);
            if (handler != null) {
                handler.onMessage(message);
                delivered = true;
            }
        }
        if (!delivered) {
            throw new AssertionError("No subscription on " + subscribedSubject);
        }
    }

    private static final class FakeDispatcher implements NatsDispatcher {
        private final Map<String, MessageHandler> subscriptions = new ConcurrentHashMap<>();

        @Override
        public Subscription subscribe(String subject, MessageHandler handler) {
            subscriptions.put(subject, handler);
            return () -> subscriptions.remove(subject, handler);
        }

        @Override
        public void close() {
            subscriptions.clear();
        }
    }
}
