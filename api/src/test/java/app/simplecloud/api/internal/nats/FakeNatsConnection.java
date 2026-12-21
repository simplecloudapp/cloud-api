package app.simplecloud.api.internal.nats;

import io.nats.client.Connection;
import io.nats.client.Dispatcher;
import io.nats.client.Message;
import io.nats.client.MessageHandler;
import io.nats.client.Subscription;
import io.nats.client.impl.NatsMessage;

import java.lang.reflect.Proxy;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * A NATS connection for tests. Requests are answered by a handler, subscriptions and publishes are recorded.
 */
public final class FakeNatsConnection implements NatsBrokerConnection {

    @FunctionalInterface
    public interface RequestHandler {
        Message request(String subject, byte[] data, Duration timeout) throws Exception;
    }

    private final RequestHandler requestHandler;
    private final Map<String, MessageHandler> subscriptions = new ConcurrentHashMap<>();
    private final List<Message> published = new CopyOnWriteArrayList<>();
    private final Connection connection;
    private volatile boolean closed;
    private volatile Connection.Status status = Connection.Status.CONNECTED;

    private FakeNatsConnection(RequestHandler requestHandler) {
        this.requestHandler = requestHandler;
        this.connection = (Connection) Proxy.newProxyInstance(
                Connection.class.getClassLoader(),
                new Class<?>[]{Connection.class},
                (proxy, method, args) -> handleConnectionCall(method.getName(), args)
        );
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

    public Connection connection() {
        return connection;
    }

    /**
     * Delivers a message to the handler subscribed to {@code subscribedSubject}.
     */
    public void deliver(String subscribedSubject, Message message) throws InterruptedException {
        MessageHandler handler = subscriptions.get(subscribedSubject);
        if (handler == null) {
            throw new AssertionError("No subscription on " + subscribedSubject);
        }
        handler.onMessage(message);
    }

    public void close() {
        closed = true;
    }

    @Override
    public boolean isConnected() {
        return !closed && status == Connection.Status.CONNECTED;
    }

    @Override
    public boolean isFromCurrentConnection(Message message) {
        return !closed;
    }

    public void setStatus(Connection.Status status) {
        this.status = status;
    }

    public List<Message> published() {
        return published;
    }

    public Set<String> subscribedSubjects() {
        return Set.copyOf(subscriptions.keySet());
    }

    private Object handleConnectionCall(String methodName, Object[] args) throws Exception {
        if (methodName.equals("request") && args.length == 3 && args[2] instanceof Duration timeout) {
            return requestHandler.request((String) args[0], (byte[]) args[1], timeout);
        }
        if (methodName.equals("publish") && args.length == 2 && args[1] instanceof byte[] data) {
            Message message = NatsMessage.builder().subject((String) args[0]).data(data).build();
            published.add(message);
            return null;
        }
        if (methodName.equals("createDispatcher")) {
            return createDispatcher();
        }
        if (methodName.equals("closeDispatcher")) {
            closeDispatcher();
            return null;
        }
        if (methodName.equals("getStatus")) {
            return status;
        }
        throw new AssertionError("Unexpected connection call: " + methodName);
    }

    private void closeDispatcher() {
        if (closed) {
            // What jnats throws for a closed connection.
            throw new IllegalStateException("Connection is Closed");
        }
        subscriptions.clear();
    }

    private Dispatcher createDispatcher() {
        return (Dispatcher) Proxy.newProxyInstance(
                Dispatcher.class.getClassLoader(),
                new Class<?>[]{Dispatcher.class},
                (dispatcher, method, args) -> handleDispatcherCall(dispatcher, method.getName(), args)
        );
    }

    private Object handleDispatcherCall(Object dispatcher, String methodName, Object[] args) {
        if (methodName.equals("subscribe") && args.length == 2 && args[1] instanceof MessageHandler handler) {
            String subject = (String) args[0];
            subscriptions.put(subject, handler);
            return createSubscription(subject, handler);
        }
        if (methodName.equals("unsubscribe") && args.length == 1 && args[0] instanceof String subject) {
            subscriptions.remove(subject);
            return dispatcher;
        }
        throw new AssertionError("Unexpected dispatcher call: " + methodName);
    }

    // Active until unsubscribed or until its dispatcher closes.
    private Subscription createSubscription(String subject, MessageHandler handler) {
        return (Subscription) Proxy.newProxyInstance(
                Subscription.class.getClassLoader(),
                new Class<?>[]{Subscription.class},
                (subscription, method, args) -> handleSubscriptionCall(subject, handler, method.getName())
        );
    }

    private Object handleSubscriptionCall(String subject, MessageHandler handler, String methodName) {
        if (methodName.equals("isActive")) {
            return subscriptions.get(subject) == handler;
        }
        if (methodName.equals("unsubscribe")) {
            subscriptions.remove(subject, handler);
            return null;
        }
        throw new AssertionError("Unexpected subscription call: " + methodName);
    }
}
