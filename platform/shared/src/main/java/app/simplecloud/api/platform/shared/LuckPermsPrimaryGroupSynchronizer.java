package app.simplecloud.api.platform.shared;

import app.simplecloud.api.CloudApi;
import app.simplecloud.api.internal.integration.player.ProxyPlayers;
import app.simplecloud.api.player.CloudPlayer;
import net.luckperms.api.LuckPerms;
import net.luckperms.api.event.EventSubscription;
import net.luckperms.api.event.user.UserDataRecalculateEvent;
import net.luckperms.api.model.user.User;

import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Stores each player's LuckPerms primary group in their {@value #PRIMARY_GROUP_PROPERTY} cloud property
 * and keeps it current while they are on this proxy.
 */
public final class LuckPermsPrimaryGroupSynchronizer implements LuckPermsSynchronizer {

    public static final String PRIMARY_GROUP_PROPERTY = "luckperms-primary-group";

    private final CloudApi cloudApi;
    private final LuckPerms luckPerms;
    private final Object plugin;
    private final ProxyPlayers proxyPlayers;
    private final FailureLog failureLog;
    // Players whose login the controller accepted; only their primary groups are stored.
    private final Set<UUID> synchronizedPlayers = ConcurrentHashMap.newKeySet();
    // The primary group last stored in each player's cloud properties.
    private final Map<UUID, String> storedPrimaryGroups = new ConcurrentHashMap<>();
    // Each player's last update that has not finished. The next one starts after it.
    private final Map<UUID, CompletableFuture<Void>> lastUpdates = new ConcurrentHashMap<>();

    private EventSubscription<UserDataRecalculateEvent> subscription;
    private volatile boolean running;

    public LuckPermsPrimaryGroupSynchronizer(
            CloudApi cloudApi,
            LuckPerms luckPerms,
            Object plugin,
            ProxyPlayers proxyPlayers,
            FailureLog failureLog
    ) {
        this.cloudApi = cloudApi;
        this.luckPerms = luckPerms;
        this.plugin = plugin;
        this.proxyPlayers = proxyPlayers;
        this.failureLog = failureLog;
    }

    public void start() {
        if (subscription != null) {
            return;
        }
        subscription = luckPerms.getEventBus().subscribe(
                plugin,
                UserDataRecalculateEvent.class,
                event -> queueUpdate(event.getUser().getUniqueId())
        );
        running = true;
    }

    @Override
    public void stop() {
        running = false;
        if (subscription != null) {
            subscription.close();
            subscription = null;
        }
        synchronizedPlayers.clear();
        storedPrimaryGroups.clear();
    }

    @Override
    public void startSynchronizing(UUID playerId) {
        if (!running) {
            return;
        }
        if (!isOnline(playerId)) {
            return;
        }
        synchronizedPlayers.add(playerId);
        queueUpdate(playerId);
    }

    @Override
    public void stopSynchronizing(UUID playerId) {
        synchronizedPlayers.remove(playerId);
        storedPrimaryGroups.remove(playerId);
    }

    /** Updates for one player run one after another, so the group they have last is also stored last. */
    private synchronized void queueUpdate(UUID playerId) {
        if (!shouldSynchronize(playerId)) {
            return;
        }
        CompletableFuture<Void> previousUpdate =
                lastUpdates.getOrDefault(playerId, CompletableFuture.completedFuture(null));
        CompletableFuture<Void> update = previousUpdate
                .thenCompose(ignored -> updatePrimaryGroup(playerId))
                .exceptionally(failure -> {
                    failureLog.logFailure("Failed to synchronize the LuckPerms primary group of " + playerId, failure);
                    return null;
                });
        lastUpdates.put(playerId, update);
        update.thenRun(() -> lastUpdates.remove(playerId, update));
    }

    private CompletableFuture<Void> updatePrimaryGroup(UUID playerId) {
        if (!shouldSynchronize(playerId)) {
            return CompletableFuture.completedFuture(null);
        }
        User user = luckPerms.getUserManager().getUser(playerId);
        if (user == null) {
            return CompletableFuture.completedFuture(null);
        }
        String primaryGroup = user.getPrimaryGroup();
        if (primaryGroup.equals(storedPrimaryGroups.get(playerId))) {
            return CompletableFuture.completedFuture(null);
        }
        CompletableFuture<Optional<CloudPlayer>> lookup = cloudApi.player().find(playerId);
        return lookup.thenCompose(cloudPlayer -> {
            if (cloudPlayer.isEmpty()) {
                return CompletableFuture.completedFuture(null);
            }
            return updatePropertyIfChanged(cloudPlayer.get(), playerId, primaryGroup)
                    .thenRun(() -> rememberStoredPrimaryGroup(playerId, primaryGroup));
        });
    }

    private CompletableFuture<?> updatePropertyIfChanged(CloudPlayer cloudPlayer, UUID playerId, String primaryGroup) {
        String propertyValue = cloudPlayer.getProperties().get(PRIMARY_GROUP_PROPERTY);
        if (primaryGroup.equals(propertyValue)) {
            return CompletableFuture.completedFuture(null);
        }
        return cloudApi.player().updatePlayerProperty(playerId, PRIMARY_GROUP_PROPERTY, primaryGroup);
    }

    private void rememberStoredPrimaryGroup(UUID playerId, String primaryGroup) {
        if (shouldSynchronize(playerId)) {
            storedPrimaryGroups.put(playerId, primaryGroup);
        }
    }

    private boolean shouldSynchronize(UUID playerId) {
        return running && synchronizedPlayers.contains(playerId) && isOnline(playerId);
    }

    private boolean isOnline(UUID playerId) {
        return proxyPlayers.findPlayer(playerId).isPresent();
    }
}
