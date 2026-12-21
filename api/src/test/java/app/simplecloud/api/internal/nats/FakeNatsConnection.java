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

/**
 * A NATS connection for tests. Requests are answered by a handler, subscriptions and publishes are recorded.
 */
public final class FakeNatsConnection implements NatsClient {

    @FunctionalInterface
    public interface RequestHandler {
        Message request(String subject, byte[] data, Duration timeout) throws Exception;
    }

    private final RequestHandler requestHandler;
    private final List<FakeDispatcher> dispatchers = new CopyOnWriteArrayList<>();
    private final List<Message> published = new CopyOnWriteArrayList<>();
    private boolean connected = true;
    private Throwable publishFailure;

    private FakeNatsConnection(RequestHandler requestHandler) {
        this.requestHandler = requestHandler;
    }

    public static FakeNatsConnection answering(RequestHandler requestHandler) {
        return new FakeNatsConnection(requestHandler);
    }

    public static FakeNatsConnection withoutRequests() {
        return new FakeNatsConnection((subject, data, timeout) -> {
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
        public void drain() {
            close();
        }

        @Override
        public void close() {
            subscriptions.clear();
        }
    }
}
