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
import java.util.Locale;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Invalidates cache entries as soon as NATS events arrive, so event handlers that read through the API
 * see the state the event describes.
 */
public class CacheEventListener {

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
        invalidateKey(QueryKey.of("server", serverId.toLowerCase(Locale.ROOT)));
        invalidatePattern(QueryKey.of("servers"));
        invalidatePattern(QueryKey.of("server", "numerical"));
    }

    private void invalidateAllServers() {
        invalidatePattern(QueryKey.of("servers"));
        invalidatePattern(QueryKey.of("server"));
    }

    private void invalidateGroup(String groupId) {
        invalidateKey(QueryKey.of("group", groupId.toLowerCase(Locale.ROOT)));
        invalidatePattern(QueryKey.of("groups"));
        invalidatePattern(QueryKey.of("group", "name"));
    }

    private void invalidateBlueprint(String blueprintId) {
        invalidateKey(QueryKey.of("blueprint", blueprintId.toLowerCase(Locale.ROOT)));
        invalidatePattern(QueryKey.of("blueprints"));
        invalidatePattern(QueryKey.of("blueprint", "name"));
    }

    private void invalidatePersistentServer(String persistentServerId) {
        invalidateKey(QueryKey.of("persistentServer", persistentServerId.toLowerCase(Locale.ROOT)));
        invalidatePattern(QueryKey.of("persistentServers"));
        invalidatePattern(QueryKey.of("persistentServer", "name"));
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
