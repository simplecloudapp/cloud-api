package app.simplecloud.api.internal.cache;

import app.simplecloud.api.cache.QueryCache;
import app.simplecloud.api.cache.QueryKey;
import app.simplecloud.api.event.EventApi;
import app.simplecloud.api.event.Subscription;
import app.simplecloud.api.event.blueprint.BlueprintEventApi;
import app.simplecloud.api.event.group.GroupEventApi;
import app.simplecloud.api.event.persistentserver.PersistentServerEventApi;
import app.simplecloud.api.event.server.ServerEventApi;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;

/**
 * Invalidates cache entries when NATS events arrive.
 *
 * <p>Invalidations are batched: the first event opens a window of {@code batchWindowMs}, events
 * arriving inside it join the batch, and the batch is applied when the window closes. Later
 * events never postpone a pending batch, so every event is applied at most one window after it
 * arrives, even while events keep coming, such as during a rolling restart.
 */
public class CacheEventListener {

    private final QueryCache cache;
    private final long batchWindowMs;
    private final List<Subscription> subscriptions = new ArrayList<>();
    private final ScheduledExecutorService scheduler = Executors.newSingleThreadScheduledExecutor(runnable -> {
        Thread thread = new Thread(runnable, "CacheEventListener-Flush");
        thread.setDaemon(true);
        return thread;
    });

    private final Set<QueryKey> pendingKeys = new HashSet<>();
    private final Set<QueryKey> pendingPatterns = new HashSet<>();
    private ScheduledFuture<?> pendingFlush;
    private boolean shutdown;

    public CacheEventListener(QueryCache cache, EventApi eventApi, long batchWindowMs) {
        this.cache = cache;
        this.batchWindowMs = batchWindowMs;
        subscribeToServerEvents(eventApi.server());
        subscribeToGroupEvents(eventApi.group());
        subscribeToBlueprintEvents(eventApi.blueprint());
        subscribeToPersistentServerEvents(eventApi.persistentServer());
    }

    private void subscribeToServerEvents(ServerEventApi events) {
        subscriptions.add(events.onStarted(event -> queueServerInvalidation(event.getServerId())));
        subscriptions.add(events.onStopped(event -> queueServerInvalidation(event.getServerId())));
        subscriptions.add(events.onStateChanged(event -> queueServerInvalidation(event.getServerId())));
        subscriptions.add(events.onDeleted(event -> queueServerInvalidation(event.getServerId())));
        subscriptions.add(events.onUpdated(event -> queueServerInvalidation(event.getServerId())));
    }

    private void subscribeToGroupEvents(GroupEventApi events) {
        subscriptions.add(events.onCreated(event -> queueGroupInvalidation(event.getServerGroupId())));
        subscriptions.add(events.onUpdated(event -> {
            queueGroupInvalidation(event.getServerGroupId());
            queueAllServersInvalidation();
        }));
        subscriptions.add(events.onDeleted(event -> queueGroupInvalidation(event.getServerGroupId())));
    }

    private void subscribeToBlueprintEvents(BlueprintEventApi events) {
        subscriptions.add(events.onCreated(event -> queueBlueprintInvalidation(event.getBlueprintId())));
        subscriptions.add(events.onUpdated(event -> {
            queueBlueprintInvalidation(event.getBlueprintId());
            queueAllServersInvalidation();
        }));
        subscriptions.add(events.onDeleted(event -> queueBlueprintInvalidation(event.getBlueprintId())));
    }

    private void subscribeToPersistentServerEvents(PersistentServerEventApi events) {
        subscriptions.add(events.onCreated(event -> queuePersistentServerInvalidation(event.getPersistentServerId())));
        subscriptions.add(events.onStarted(event -> queuePersistentServerInvalidation(event.getPersistentServerId())));
        subscriptions.add(events.onStopped(event -> queuePersistentServerInvalidation(event.getPersistentServerId())));
        subscriptions.add(events.onUpdated(event -> {
            queuePersistentServerInvalidation(event.getPersistentServerId());
            queueAllServersInvalidation();
        }));
        subscriptions.add(events.onDeleted(event -> queuePersistentServerInvalidation(event.getPersistentServerId())));
    }

    private void queueServerInvalidation(String serverId) {
        queueKey(QueryKey.of("server", serverId.toLowerCase(Locale.ROOT)));
        queuePattern(QueryKey.of("servers"));
        queuePattern(QueryKey.of("server", "numerical"));
    }

    private void queueAllServersInvalidation() {
        queuePattern(QueryKey.of("servers"));
        queuePattern(QueryKey.of("server"));
    }

    private void queueGroupInvalidation(String groupId) {
        queueKey(QueryKey.of("group", groupId.toLowerCase(Locale.ROOT)));
        queuePattern(QueryKey.of("groups"));
        queuePattern(QueryKey.of("group", "name"));
    }

    private void queueBlueprintInvalidation(String blueprintId) {
        queueKey(QueryKey.of("blueprint", blueprintId.toLowerCase(Locale.ROOT)));
        queuePattern(QueryKey.of("blueprints"));
        queuePattern(QueryKey.of("blueprint", "name"));
    }

    private void queuePersistentServerInvalidation(String persistentServerId) {
        queueKey(QueryKey.of("persistentServer", persistentServerId.toLowerCase(Locale.ROOT)));
        queuePattern(QueryKey.of("persistentServers"));
        queuePattern(QueryKey.of("persistentServer", "name"));
    }

    private synchronized void queueKey(QueryKey key) {
        if (shutdown) {
            return;
        }
        pendingKeys.add(key);
        scheduleFlushIfNoneScheduled();
    }

    private synchronized void queuePattern(QueryKey pattern) {
        if (shutdown) {
            return;
        }
        pendingPatterns.add(pattern);
        scheduleFlushIfNoneScheduled();
    }

    private void scheduleFlushIfNoneScheduled() {
        if (pendingFlush != null) {
            return;
        }
        pendingFlush = scheduler.schedule(this::flush, batchWindowMs, TimeUnit.MILLISECONDS);
    }

    private synchronized void flush() {
        pendingFlush = null;

        for (QueryKey pattern : pendingPatterns) {
            cache.invalidateAll(pattern);
        }
        pendingPatterns.clear();

        for (QueryKey key : pendingKeys) {
            cache.invalidate(key);
        }
        pendingKeys.clear();
    }

    /**
     * Unsubscribes from all events, stops the batch scheduler and applies the invalidations
     * that were still waiting for their window to close.
     */
    public void shutdown() {
        synchronized (this) {
            if (shutdown) {
                return;
            }
            shutdown = true;

            if (pendingFlush != null) {
                pendingFlush.cancel(false);
            }
        }

        subscriptions.forEach(Subscription::close);
        subscriptions.clear();

        scheduler.shutdown();
        try {
            if (!scheduler.awaitTermination(1, TimeUnit.SECONDS)) {
                scheduler.shutdownNow();
            }
        } catch (InterruptedException e) {
            scheduler.shutdownNow();
            Thread.currentThread().interrupt();
        }

        flush();
    }
}
