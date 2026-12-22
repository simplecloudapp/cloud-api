package app.simplecloud.api.internal.cache;

import app.simplecloud.api.cache.QueryCache;
import app.simplecloud.api.cache.QueryKey;
import app.simplecloud.api.event.EventApi;
import app.simplecloud.api.event.Subscription;
import app.simplecloud.api.event.group.GroupEventApi;
import app.simplecloud.api.event.persistentserver.PersistentServerEventApi;
import app.simplecloud.api.event.server.ServerEventApi;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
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
 * events never postpone a pending batch, so a steady stream of events, such as during a rolling
 * restart, cannot hold it back. The window opens when the invalidator gets the event, which can be
 * later than its arrival if another handler is still busy.
 */
public class CacheInvalidator {

    private final QueryCache cache;
    private final long batchWindowMs;
    private final List<Subscription> subscriptions = new ArrayList<>();
    private final ScheduledExecutorService scheduler = Executors.newSingleThreadScheduledExecutor(runnable -> {
        Thread thread = new Thread(runnable, "CacheInvalidator");
        thread.setDaemon(true);
        return thread;
    });

    // Guarded by this.
    private final Set<QueryKey> pendingKeys = new HashSet<>();
    private final Set<QueryKey> pendingPatterns = new HashSet<>();
    private ScheduledFuture<?> scheduledBatch;
    private boolean shutdown;

    public CacheInvalidator(QueryCache cache, long batchWindowMs) {
        this.cache = cache;
        this.batchWindowMs = batchWindowMs;
    }

    public void subscribeTo(EventApi eventApi) {
        subscribeToServerEvents(eventApi.server());
        subscribeToGroupEvents(eventApi.group());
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
        subscriptions.add(events.onUpdated(event -> queueEditedGroupInvalidation(event.getServerGroupId())));
        subscriptions.add(events.onDeleted(event -> queueGroupInvalidation(event.getServerGroupId())));
    }

    private void subscribeToPersistentServerEvents(PersistentServerEventApi events) {
        subscriptions.add(events.onCreated(event -> queuePersistentServerInvalidation(event.getPersistentServerId())));
        subscriptions.add(events.onStarted(event -> queuePersistentServerInvalidation(event.getPersistentServerId())));
        subscriptions.add(events.onStopped(event -> queuePersistentServerInvalidation(event.getPersistentServerId())));
        subscriptions.add(events.onUpdated(event -> queueEditedPersistentServerInvalidation(event.getPersistentServerId())));
        subscriptions.add(events.onDeleted(event -> queuePersistentServerInvalidation(event.getPersistentServerId())));
    }

    private void queueServerInvalidation(String serverId) {
        queueInvalidation(ServerCacheKeys.byId(serverId), ServerCacheKeys.LIST_AND_NUMERICAL_ID_PATTERNS);
    }

    private void queueGroupInvalidation(String groupId) {
        queueInvalidation(GroupCacheKeys.byId(groupId), GroupCacheKeys.LIST_AND_NAME_PATTERNS);
    }

    private void queueEditedGroupInvalidation(String groupId) {
        queueInvalidation(GroupCacheKeys.byId(groupId), GroupCacheKeys.OUTDATED_BY_EDIT);
    }

    private void queuePersistentServerInvalidation(String persistentServerId) {
        queueInvalidation(
                PersistentServerCacheKeys.byId(persistentServerId),
                PersistentServerCacheKeys.LIST_AND_NAME_PATTERNS
        );
    }

    private void queueEditedPersistentServerInvalidation(String persistentServerId) {
        queueInvalidation(
                PersistentServerCacheKeys.byId(persistentServerId),
                PersistentServerCacheKeys.OUTDATED_BY_EDIT
        );
    }

    private synchronized void queueInvalidation(QueryKey key, List<QueryKey> patterns) {
        if (shutdown) {
            return;
        }
        pendingKeys.add(key);
        pendingPatterns.addAll(patterns);
        scheduleBatchIfNoneScheduled();
    }

    // Caller holds this.
    private void scheduleBatchIfNoneScheduled() {
        if (scheduledBatch != null) {
            return;
        }
        scheduledBatch = scheduler.schedule(this::applyPendingInvalidations, batchWindowMs, TimeUnit.MILLISECONDS);
    }

    private synchronized void applyPendingInvalidations() {
        scheduledBatch = null;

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

            if (scheduledBatch != null) {
                scheduledBatch.cancel(false);
            }
        }

        try {
            subscriptions.forEach(Subscription::close);
        } finally {
            subscriptions.clear();
            stopScheduler();
            applyPendingInvalidations();
        }
    }

    private void stopScheduler() {
        scheduler.shutdown();
        try {
            boolean terminated = scheduler.awaitTermination(1, TimeUnit.SECONDS);
            if (!terminated) {
                scheduler.shutdownNow();
            }
        } catch (InterruptedException e) {
            scheduler.shutdownNow();
            Thread.currentThread().interrupt();
        }
    }
}
