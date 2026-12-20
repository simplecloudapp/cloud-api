package app.simplecloud.api.internal.nats;

import app.simplecloud.api.CloudApiException;
import app.simplecloud.api.internal.connection.BrokerConnection;
import io.nats.client.Connection;
import io.nats.client.Dispatcher;
import io.nats.client.MessageHandler;
import io.nats.client.Nats;
import io.nats.client.Options;
import io.nats.client.Subscription;

import java.io.IOException;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import java.util.logging.Level;
import java.util.logging.Logger;

public final class NatsFailoverConnectionManager {

    private static final Logger LOGGER = Logger.getLogger(NatsFailoverConnectionManager.class.getName());
    private static final Duration FLUSH_BEFORE_CLOSE_TIMEOUT = Duration.ofSeconds(1);

    private final String natsUrl;
    private final String networkId;
    private final String networkSecret;
    private final Duration failoverReconnectAfter;
    private final SimpleCloudNatsListener natsListener;

    private final CompletableFuture<Void> firstConnection = new CompletableFuture<>();
    private final AtomicReference<Connection> connectionRef;
    private final BrokerConnection brokerConnection;
    private final Connection connectionProxy;
    private final List<DispatcherProxyState> dispatchers = new CopyOnWriteArrayList<>();
    private final Object bindLock = new Object();
    private boolean shutdown;
    private final AtomicBoolean reconnecting = new AtomicBoolean(false);
    private final AtomicLong reconnectingSince = new AtomicLong(-1);

    private final ScheduledExecutorService monitorExecutor;
    private final ScheduledExecutorService reconnectExecutor;
    private final NatsThreads natsThreads;

    public NatsFailoverConnectionManager(
            String natsUrl,
            String networkId,
            String networkSecret,
            Duration failoverReconnectAfter
    ) {
        this(natsUrl, networkId, networkSecret, failoverReconnectAfter, NatsThreads.JNATS_DEFAULT);
    }

    private NatsFailoverConnectionManager(
            String natsUrl,
            String networkId,
            String networkSecret,
            Duration failoverReconnectAfter,
            NatsThreads natsThreads
    ) {
        this.natsUrl = natsUrl;
        this.networkId = networkId;
        this.networkSecret = networkSecret;
        this.failoverReconnectAfter = failoverReconnectAfter == null ? Duration.ofSeconds(30) : failoverReconnectAfter;
        this.natsThreads = natsThreads;
        this.connectionRef = new AtomicReference<>(null);
        this.brokerConnection = new NatsBrokerConnection(connectionRef);
        this.natsListener = new SimpleCloudNatsListener(connectionRef);
        this.connectionProxy = createConnectionProxy();

        this.monitorExecutor = Executors.newSingleThreadScheduledExecutor(daemonFactory("simplecloud-nats-failover-monitor"));
        this.reconnectExecutor = Executors.newSingleThreadScheduledExecutor(daemonFactory("simplecloud-nats-failover-reconnect"));

        scheduleReconnect("no NATS connection has been established", true);
        this.monitorExecutor.scheduleAtFixedRate(this::monitorConnection, 2, 2, TimeUnit.SECONDS);
    }

    /**
     * For a connection that must not keep the JVM alive, because the platform may never close it.
     */
    public static NatsFailoverConnectionManager createOnDaemonThreads(
            String natsUrl,
            String networkId,
            String networkSecret,
            Duration failoverReconnectAfter
    ) {
        return new NatsFailoverConnectionManager(
                natsUrl, networkId, networkSecret, failoverReconnectAfter, new DaemonNatsThreads()
        );
    }

    public Connection getConnection() {
        return connectionProxy;
    }

    public BrokerConnection getBrokerConnection() {
        return brokerConnection;
    }

    private record NatsBrokerConnection(AtomicReference<Connection> current) implements BrokerConnection {
        @Override
        public boolean isConnected() {
            Connection connection = current.get();
            return connection != null && connection.getStatus() == Connection.Status.CONNECTED;
        }
    }

    public void startSubscriber(NatsSubscriber subscriber) {
        natsListener.startSubscriber(subscriber, connectionProxy);
        firstConnection.thenRunAsync(subscriber::onFirstConnection, Thread::startVirtualThread);
    }

    public void shutdown() {
        monitorExecutor.shutdownNow();
        reconnectExecutor.shutdownNow();
        Connection connection;
        synchronized (bindLock) {
            shutdown = true;
            connection = connectionRef.get();
        }
        try {
            natsListener.closeSubscribers();
        } finally {
            closeConnectionAndThreads(connection);
        }
    }

    private void closeConnectionAndThreads(Connection connection) {
        try {
            flushAndClose(connection);
        } finally {
            natsThreads.shutdown();
        }
    }

    private static void flushAndClose(Connection connection) {
        if (connection == null) {
            return;
        }
        flushIfConnected(connection);
        try {
            connection.close();
        } catch (InterruptedException e) {
            throw new RuntimeException(e);
        }
    }

    /**
     * jnats {@code close()} discards what still waits in the outgoing queue, so this pushes it out first.
     * A connection that is down is skipped: jnats would wait up to the timeout for it to come back.
     */
    static void flushIfConnected(Connection connection) {
        if (connection.getStatus() != Connection.Status.CONNECTED) {
            return;
        }
        try {
            connection.flush(FLUSH_BEFORE_CLOSE_TIMEOUT);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            LOGGER.warning("Interrupted while flushing NATS connection before close; unsent messages may be lost");
        } catch (Exception e) {
            LOGGER.warning("Failed to flush NATS connection before close; unsent messages may be lost: " + e);
        }
    }

    private void monitorConnection() {
        try {
            Connection connection = connectionRef.get();
            if (connection == null) {
                reconnectingSince.set(-1);
                scheduleReconnect("no NATS connection has been established", false);
                return;
            }

            Connection.Status status = connection.getStatus();
            long now = System.currentTimeMillis();

            if (status == Connection.Status.CLOSED) {
                reconnectingSince.set(-1);
                scheduleReconnect("connection is CLOSED", false);
                return;
            }

            if (status == Connection.Status.RECONNECTING || status == Connection.Status.DISCONNECTED) {
                long since = reconnectingSince.updateAndGet(current -> current == -1 ? now : current);
                if (!failoverReconnectAfter.isZero()
                        && !failoverReconnectAfter.isNegative()
                        && now - since >= failoverReconnectAfter.toMillis()) {
                    reconnectingSince.set(-1);
                    scheduleReconnect(
                            "connection stayed " + status + " for at least " + failoverReconnectAfter,
                            false
                    );
                }
                return;
            }

            reconnectingSince.set(-1);
        } catch (Exception e) {
            LOGGER.log(Level.WARNING, "Failed to monitor NATS connection state", e);
        }
    }

    private void scheduleReconnect(String reason, boolean initialConnection) {
        boolean claimedReconnect = reconnecting.compareAndSet(false, true);
        if (!claimedReconnect) {
            return;
        }

        reconnectExecutor.execute(() -> {
            try {
                reconnectLoop(reason, initialConnection);
            } finally {
                reconnecting.set(false);
            }
        });
    }

    private void reconnectLoop(String reason, boolean initialConnection) {
        if (initialConnection) {
            LOGGER.fine("Establishing initial NATS connection");
        } else {
            LOGGER.warning("Forcing full NATS reconnect: " + reason);
        }

        long backoffMillis = 1000L;
        final long maxBackoffMillis = 30_000L;

        while (!Thread.currentThread().isInterrupted()) {
            try {
                connectIfNeeded(initialConnection);
                return;
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                LOGGER.log(Level.WARNING, "Interrupted while reconnecting NATS", e);
                return;
            } catch (Exception e) {
                String connectionDescription = initialConnection ? "initial NATS connection" : "new NATS connection";
                LOGGER.warning("Failed to establish " + connectionDescription + ", retrying in "
                        + Duration.ofMillis(backoffMillis) + ": " + e.getMessage());
                try {
                    Thread.sleep(backoffMillis);
                } catch (InterruptedException interruptedException) {
                    Thread.currentThread().interrupt();
                    LOGGER.log(Level.WARNING, "Interrupted while waiting for next NATS reconnect retry", interruptedException);
                    return;
                }
                backoffMillis = Math.min(backoffMillis * 2, maxBackoffMillis);
            }
        }
    }

    private void connectIfNeeded(boolean initialConnection) throws IOException, InterruptedException {
        if (brokerConnection.isConnected()) {
            return;
        }

        Connection newConnection = createConnection();
        Connection oldConnection;
        List<Dispatcher> previousDispatchers;
        synchronized (bindLock) {
            if (shutdown) {
                newConnection.close();
                return;
            }
            // jnats can recover the original connection while we open its replacement.
            if (brokerConnection.isConnected()) {
                newConnection.close();
                return;
            }
            try {
                previousDispatchers = rebindDispatchers(newConnection);
            } catch (Exception rebindException) {
                newConnection.close();
                throw rebindException;
            }
            oldConnection = connectionRef.getAndSet(newConnection);
        }

        firstConnection.complete(null);
        // Draining flushes the old connection, which blocks while it is down, so it must not hold bindLock.
        drainQuietly(previousDispatchers);
        if (oldConnection != null && oldConnection != newConnection) {
            flushIfConnected(oldConnection);
            oldConnection.close();
        }
        if (initialConnection) {
            LOGGER.fine("Initial NATS connection established");
        } else {
            LOGGER.info("Successfully established a new NATS connection after forced failover reconnect");
            // After the old connection closed, so what it delivered counts as before the interruption.
            natsListener.reportConnectionChange();
        }
    }

    private List<Dispatcher> rebindDispatchers(Connection newConnection) {
        List<Dispatcher> previousDispatchers = new ArrayList<>();
        for (DispatcherProxyState dispatcherState : dispatchers) {
            Dispatcher previous = dispatcherState.rebind(newConnection);
            if (previous != null) {
                previousDispatchers.add(previous);
            }
        }
        return previousDispatchers;
    }

    private static void drainQuietly(List<Dispatcher> dispatchers) {
        for (Dispatcher dispatcher : dispatchers) {
            try {
                dispatcher.drain(Duration.ofSeconds(1));
            } catch (Exception ignored) {
            }
        }
    }

    private Connection createConnection() throws IOException, InterruptedException {
        return Nats.connect(createOptions(natsUrl, networkId, networkSecret, natsListener, natsThreads));
    }

    static Options createOptions(
            String natsUrl,
            String networkId,
            String networkSecret,
            SimpleCloudNatsListener listener,
            NatsThreads natsThreads
    ) {
        Options.Builder optionsBuilder = Options.builder()
                .server(natsUrl)
                .userInfo(networkId, networkSecret)
                .inboxPrefix(networkId + "._INBOX")
                .maxReconnects(-1)
                .errorListener(listener)
                .connectionListener(listener);
        natsThreads.applyTo(optionsBuilder);
        return optionsBuilder.build();
    }

    private Connection createConnectionProxy() {
        InvocationHandler handler = (proxy, method, args) -> {
            if (method.getName().equals("createDispatcher")) {
                MessageHandler messageHandler = null;
                if (args != null && args.length > 0) {
                    messageHandler = (MessageHandler) args[0];
                }
                synchronized (bindLock) {
                    DispatcherProxyState dispatcherState = new DispatcherProxyState(messageHandler);
                    dispatchers.add(dispatcherState);
                    return dispatcherState.proxy;
                }
            }

            if (method.getName().equals("closeDispatcher") && args != null && args.length == 1) {
                for (DispatcherProxyState dispatcherState : dispatchers) {
                    if (dispatcherState.proxy == args[0]) {
                        // A failover must not replace or close the connection while it removes this dispatcher.
                        synchronized (bindLock) {
                            Dispatcher delegate = dispatcherState.close();
                            Connection connection = connectionRef.get();
                            if (delegate != null && connection != null) {
                                connection.closeDispatcher(delegate);
                            }
                        }
                        return null;
                    }
                }
            }

            if (method.getName().equals("close")) {
                shutdown();
                return null;
            }

            Connection connection = connectionRef.get();
            if (connection == null) {
                return switch (method.getName()) {
                    case "getStatus" -> Connection.Status.DISCONNECTED;
                    case "toString" -> "NATS connection proxy (disconnected)";
                    case "hashCode" -> System.identityHashCode(connectionProxy);
                    case "equals" -> args != null && args.length > 0 && proxy == args[0];
                    default -> throw new CloudApiException(
                            CloudApiException.Reason.UNAVAILABLE,
                            "NATS connection to " + natsUrl + " is not established"
                    );
                };
            }

            return invoke(method, connection, args);
        };

        return (Connection) Proxy.newProxyInstance(
                Connection.class.getClassLoader(),
                new Class<?>[]{Connection.class},
                handler
        );
    }

    private static Object invoke(Method method, Object target, Object[] args) throws Throwable {
        try {
            return method.invoke(target, args);
        } catch (InvocationTargetException e) {
            throw e.getTargetException();
        }
    }

    private static ThreadFactory daemonFactory(String threadName) {
        return runnable -> {
            Thread thread = new Thread(runnable, threadName);
            thread.setDaemon(true);
            return thread;
        };
    }

    private final class DispatcherProxyState {
        private final MessageHandler messageHandler;
        private final AtomicReference<Dispatcher> delegateRef;
        private final List<SubscriptionProxyState> subscriptions = new CopyOnWriteArrayList<>();
        private final Dispatcher proxy;

        private DispatcherProxyState(MessageHandler messageHandler) {
            this.messageHandler = messageHandler;
            Connection connection = connectionRef.get();
            this.delegateRef = new AtomicReference<>(
                    connection == null ? null : connection.createDispatcher(messageHandler)
            );
            this.proxy = createDispatcherProxy();
        }

        private Dispatcher createDispatcherProxy() {
            InvocationHandler handler = (proxy, method, args) -> {
                if (isSubscribeMethod(method)) {
                    String subject = (String) args[0];
                    MessageHandler handlerArg = (MessageHandler) args[1];
                    synchronized (bindLock) {
                        Dispatcher dispatcher = delegateRef.get();
                        Subscription created = dispatcher == null ? null : (Subscription) invoke(method, dispatcher, args);
                        SubscriptionProxyState subState = new SubscriptionProxyState(this, subject, handlerArg, created);
                        subscriptions.add(subState);
                        return subState.proxy;
                    }
                }

                if (isUnsubscribeBySubject(method, args)) {
                    String subject = (String) args[0];
                    synchronized (bindLock) {
                        for (SubscriptionProxyState subscription : subscriptions) {
                            if (subscription.subject.equals(subject)) {
                                subscription.deactivate();
                                subscriptions.remove(subscription);
                            }
                        }
                        Dispatcher dispatcher = delegateRef.get();
                        return dispatcher == null ? null : invoke(method, dispatcher, args);
                    }
                }

                if (method.getName().equals("drain")) {
                    Dispatcher dispatcher = close();
                    if (dispatcher == null) {
                        return CompletableFuture.completedFuture(Boolean.TRUE);
                    }
                    return invoke(method, dispatcher, args);
                }

                Dispatcher dispatcher = delegateRef.get();
                if (dispatcher == null) {
                    return switch (method.getName()) {
                        case "toString" -> "NATS dispatcher proxy (disconnected)";
                        case "hashCode" -> System.identityHashCode(this.proxy);
                        case "equals" -> args != null && args.length > 0 && proxy == args[0];
                        default -> throw new IllegalStateException("NATS dispatcher is not established");
                    };
                }
                return invoke(method, dispatcher, args);
            };

            return (Dispatcher) Proxy.newProxyInstance(
                    Dispatcher.class.getClassLoader(),
                    new Class<?>[]{Dispatcher.class},
                    handler
            );
        }

        private Dispatcher close() {
            synchronized (bindLock) {
                dispatchers.remove(this);
                subscriptions.forEach(SubscriptionProxyState::deactivate);
                subscriptions.clear();
                return delegateRef.get();
            }
        }

        private Dispatcher rebind(Connection newConnection) {
            Dispatcher newDispatcher = newConnection.createDispatcher(messageHandler);
            for (SubscriptionProxyState subscription : subscriptions) {
                subscription.rebind(newDispatcher);
            }
            Dispatcher previous = delegateRef.getAndSet(newDispatcher);
            return previous != newDispatcher ? previous : null;
        }
    }

    private final class SubscriptionProxyState {
        private final DispatcherProxyState dispatcherState;
        private final String subject;
        private final MessageHandler messageHandler;
        private final AtomicReference<Subscription> delegateRef;
        private volatile boolean active = true;
        private final Subscription proxy;

        private SubscriptionProxyState(
                DispatcherProxyState dispatcherState,
                String subject,
                MessageHandler messageHandler,
                Subscription initialDelegate
        ) {
            this.dispatcherState = dispatcherState;
            this.subject = subject;
            this.messageHandler = messageHandler;
            this.delegateRef = new AtomicReference<>(initialDelegate);
            this.proxy = createSubscriptionProxy();
        }

        private Subscription createSubscriptionProxy() {
            InvocationHandler handler = (proxy, method, args) -> {
                if (method.getName().equals("unsubscribe")) {
                    unsubscribe(args);
                    if (method.getReturnType() == Subscription.class) {
                        return this.proxy;
                    }
                    return null;
                }
                if (method.getName().equals("drain")) {
                    unsubscribe(null);
                    return java.util.concurrent.CompletableFuture.completedFuture(Boolean.TRUE);
                }
                if (method.getName().equals("isActive")) {
                    return isActive();
                }
                Subscription subscription = delegateRef.get();
                if (subscription == null) {
                    return switch (method.getName()) {
                        case "getSubject" -> subject;
                        case "toString" -> "NATS subscription proxy (disconnected)";
                        case "hashCode" -> System.identityHashCode(this.proxy);
                        case "equals" -> args != null && args.length > 0 && proxy == args[0];
                        default -> throw new IllegalStateException("NATS subscription is not established");
                    };
                }
                return invoke(method, subscription, args);
            };

            return (Subscription) Proxy.newProxyInstance(
                    Subscription.class.getClassLoader(),
                    new Class<?>[]{Subscription.class},
                    handler
            );
        }

        // Ends at once when unsubscribed or its dispatcher closes, while jnats may still be closing the delegate.
        private boolean isActive() {
            if (!active) {
                return false;
            }
            Subscription subscription = delegateRef.get();
            return subscription == null || subscription.isActive();
        }

        private void deactivate() {
            active = false;
        }

        private void unsubscribe(Object[] args) {
            // Holds bindLock so a concurrent rebind cannot pair the old dispatcher with the new subscription.
            synchronized (bindLock) {
                boolean removed = dispatcherState.subscriptions.remove(this);
                if (!removed) {
                    return;
                }
                Dispatcher dispatcher = dispatcherState.delegateRef.get();
                Subscription subscription = delegateRef.get();
                if (dispatcher == null || subscription == null) {
                    deactivate();
                    return;
                }
                // With a message limit, jnats keeps delivering until it reaches the limit.
                if (args != null && args.length == 1 && args[0] instanceof Integer maxMessages) {
                    dispatcher.unsubscribe(subscription, maxMessages);
                    return;
                }
                deactivate();
                dispatcher.unsubscribe(subscription);
            }
        }

        private void rebind(Dispatcher newDispatcher) {
            if (!active) {
                return;
            }
            Subscription newSubscription = newDispatcher.subscribe(subject, messageHandler);
            delegateRef.set(newSubscription);
        }
    }

    private static boolean isSubscribeMethod(Method method) {
        Class<?>[] parameterTypes = method.getParameterTypes();
        return method.getName().equals("subscribe")
                && parameterTypes.length == 2
                && parameterTypes[0] == String.class
                && MessageHandler.class.isAssignableFrom(parameterTypes[1]);
    }

    private static boolean isUnsubscribeBySubject(Method method, Object[] args) {
        Class<?>[] parameterTypes = method.getParameterTypes();
        return method.getName().equals("unsubscribe")
                && args != null
                && args.length == 1
                && parameterTypes.length == 1
                && parameterTypes[0] == String.class;
    }
}
