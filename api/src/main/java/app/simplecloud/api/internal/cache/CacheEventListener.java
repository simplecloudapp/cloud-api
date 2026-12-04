package app.simplecloud.api.internal.cache;

import app.simplecloud.api.cache.QueryCache;
import app.simplecloud.api.cache.QueryKey;
import app.simplecloud.api.event.EventApi;
import app.simplecloud.api.event.Subscription;
import app.simplecloud.api.event.blueprint.BlueprintEventApi;
import app.simplecloud.api.event.group.GroupEventApi;
import app.simplecloud.api.event.persistentserver.PersistentServerEventApi;
import app.simplecloud.api.event.server.ServerEventApi;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Invalidates cache entries as soon as NATS events arrive, so event handlers that read through the API
 * see the state the event describes.
 */
public final class CacheEventListener {

    private final QueryCache cache;
    private final List<Subscription> subscriptions = new CopyOnWriteArrayList<>();
    private volatile boolean shutdown;

    public CacheEventListener(QueryCache cache, EventApi eventApi) {
        this.cache = cache;
        subscribeToServerEvents(eventApi.server());
        subscribeToGroupEvents(eventApi.group());
        subscribeToBlueprintEvents(eventApi.blueprint());
        subscribeToPersistentServerEvents(eventApi.persistentServer());
    }

    private void subscribeToServerEvents(ServerEventApi events) {
        subscriptions.add(events.onStarted(event -> invalidateServer(event.getServerId())));
        subscriptions.add(events.onStopped(event -> invalidateServer(event.getServerId())));
        subscriptions.add(events.onStateChanged(event -> invalidateServer(event.getServerId())));
        subscriptions.add(events.onDeleted(event -> invalidateServer(event.getServerId())));
        subscriptions.add(events.onUpdated(event -> invalidateServer(event.getServerId())));
    }

    private void subscribeToGroupEvents(GroupEventApi events) {
        subscriptions.add(events.onCreated(event -> invalidateGroup(event.getServerGroupId())));
        subscriptions.add(events.onUpdated(event -> {
            invalidateGroup(event.getServerGroupId());
            invalidateAllServers();
        }));
        subscriptions.add(events.onDeleted(event -> invalidateGroup(event.getServerGroupId())));
    }

    private void subscribeToBlueprintEvents(BlueprintEventApi events) {
        subscriptions.add(events.onCreated(event -> invalidateBlueprint(event.getBlueprintId())));
        subscriptions.add(events.onUpdated(event -> {
            invalidateBlueprint(event.getBlueprintId());
            invalidateAllServers();
        }));
        subscriptions.add(events.onDeleted(event -> invalidateBlueprint(event.getBlueprintId())));
    }

    private void subscribeToPersistentServerEvents(PersistentServerEventApi events) {
        subscriptions.add(events.onCreated(event -> invalidatePersistentServer(event.getPersistentServerId())));
        subscriptions.add(events.onStarted(event -> invalidatePersistentServer(event.getPersistentServerId())));
        subscriptions.add(events.onStopped(event -> invalidatePersistentServer(event.getPersistentServerId())));
        subscriptions.add(events.onUpdated(event -> {
            invalidatePersistentServer(event.getPersistentServerId());
            invalidateAllServers();
        }));
        subscriptions.add(events.onDeleted(event -> invalidatePersistentServer(event.getPersistentServerId())));
    }

    private void invalidateServer(String serverId) {
        invalidateKey(CacheKeys.server(serverId));
        invalidatePattern(CacheKeys.serverLists());
        invalidatePattern(CacheKeys.serversByNumericalId());
    }

    private void invalidateAllServers() {
        invalidatePattern(CacheKeys.serverLists());
        invalidatePattern(CacheKeys.allServers());
    }

    private void invalidateGroup(String groupId) {
        invalidateKey(CacheKeys.group(groupId));
        invalidatePattern(CacheKeys.groupLists());
        invalidatePattern(CacheKeys.groupsByName());
    }

    private void invalidateBlueprint(String blueprintId) {
        invalidateKey(CacheKeys.blueprint(blueprintId));
        invalidatePattern(CacheKeys.blueprintLists());
        invalidatePattern(CacheKeys.blueprintsByName());
    }

    private void invalidatePersistentServer(String persistentServerId) {
        invalidateKey(CacheKeys.persistentServer(persistentServerId));
        invalidatePattern(CacheKeys.persistentServerLists());
        invalidatePattern(CacheKeys.persistentServersByName());
    }

    private void invalidateKey(QueryKey key) {
        if (!shutdown) {
            cache.invalidate(key);
        }
    }

    private void invalidatePattern(QueryKey pattern) {
        if (!shutdown) {
            cache.invalidateAll(pattern);
        }
    }

    /**
     * Unsubscribes from all events.
     */
    public void shutdown() {
        if (shutdown) {
            return;
        }
        shutdown = true;
        subscriptions.forEach(Subscription::close);
        subscriptions.clear();
    }
}
