package app.simplecloud.api.platform.shared;

import app.simplecloud.api.CloudApi;
import app.simplecloud.api.internal.integration.player.ProxyPlayer;
import app.simplecloud.api.internal.integration.player.ProxyPlayers;
import app.simplecloud.api.player.CloudPlayer;
import app.simplecloud.api.player.PlayerApi;
import net.luckperms.api.LuckPerms;
import net.luckperms.api.event.EventBus;
import net.luckperms.api.event.user.UserDataRecalculateEvent;
import net.luckperms.api.model.user.User;
import net.luckperms.api.model.user.UserManager;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;

import static app.simplecloud.api.platform.shared.LuckPermsPrimaryGroupSynchronizer.PRIMARY_GROUP_PROPERTY;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class LuckPermsPrimaryGroupSynchronizerTest {

    @Test
    @SuppressWarnings({"unchecked", "rawtypes"})
    void recalculationWaitsForRegistrationAndStopsAfterDisconnect() {
        UUID playerId = UUID.randomUUID();
        CloudApi cloudApi = mock(CloudApi.class);
        PlayerApi playerApi = mock(PlayerApi.class);
        LuckPerms luckPerms = mock(LuckPerms.class);
        EventBus eventBus = mock(EventBus.class);
        UserManager userManager = mock(UserManager.class);
        User user = mock(User.class);
        CloudPlayer player = mock(CloudPlayer.class);
        UserDataRecalculateEvent event = mock(UserDataRecalculateEvent.class);
        when(cloudApi.player()).thenReturn(playerApi);
        when(luckPerms.getEventBus()).thenReturn(eventBus);
        when(luckPerms.getUserManager()).thenReturn(userManager);
        when(userManager.getUser(playerId)).thenReturn(user);
        when(user.getUniqueId()).thenReturn(playerId);
        when(user.getPrimaryGroup()).thenReturn("default");
        when(event.getUser()).thenReturn(user);
        when(player.getProperties()).thenReturn(Map.of());
        when(playerApi.find(playerId)).thenReturn(CompletableFuture.completedFuture(Optional.of(player)));
        when(playerApi.updatePlayerProperty(eq(playerId), anyString(), anyString()))
                .thenReturn(CompletableFuture.completedFuture(Map.of()));
        ProxyPlayers everyoneOnline = ignored -> Optional.of(mock(ProxyPlayer.class));
        FailureLog failOnFailure = (message, cause) -> {
            throw new AssertionError(message, cause);
        };
        LuckPermsPrimaryGroupSynchronizer synchronizer = new LuckPermsPrimaryGroupSynchronizer(
                cloudApi, luckPerms, this, everyoneOnline, failOnFailure);
        synchronizer.start();
        ArgumentCaptor<Consumer<UserDataRecalculateEvent>> callback = ArgumentCaptor.forClass(Consumer.class);
        verify(eventBus).subscribe(eq(this), eq(UserDataRecalculateEvent.class), callback.capture());

        callback.getValue().accept(event);
        verifyNoInteractions(playerApi);

        synchronizer.startSynchronizing(playerId);
        verify(playerApi).find(playerId);
        verify(playerApi).updatePlayerProperty(playerId, "luckperms-primary-group", "default");

        when(user.getPrimaryGroup()).thenReturn("admin");
        callback.getValue().accept(event);
        verify(playerApi, times(2)).find(playerId);
        verify(playerApi).updatePlayerProperty(playerId, "luckperms-primary-group", "admin");

        synchronizer.stopSynchronizing(playerId);
        callback.getValue().accept(event);
        verify(playerApi, times(2)).find(playerId);

        synchronizer.startSynchronizing(playerId);
        verify(playerApi, times(3)).find(playerId);
        synchronizer.stop();
        synchronizer.start();
        callback.getValue().accept(event);
        verify(playerApi, times(3)).find(playerId);
    }

    @Test
    void playerNotOnThisServerIsNotSynchronized() {
        UUID playerId = UUID.randomUUID();
        CloudApi cloudApi = mock(CloudApi.class);
        PlayerApi playerApi = mock(PlayerApi.class);
        when(cloudApi.player()).thenReturn(playerApi);
        LuckPerms luckPerms = mock(LuckPerms.class);
        when(luckPerms.getEventBus()).thenReturn(mock(EventBus.class));
        ProxyPlayers nobodyOnline = ignored -> Optional.empty();
        LuckPermsPrimaryGroupSynchronizer synchronizer = new LuckPermsPrimaryGroupSynchronizer(
                cloudApi, luckPerms, this, nobodyOnline, (message, cause) -> {});
        synchronizer.start();

        synchronizer.startSynchronizing(playerId);

        verifyNoInteractions(playerApi);
        verify(luckPerms, never()).getUserManager();
    }

    @Test
    void failedSynchronizationIsWrittenToTheFailureLog() {
        UUID playerId = UUID.randomUUID();
        CloudApi cloudApi = mock(CloudApi.class);
        PlayerApi playerApi = mock(PlayerApi.class);
        LuckPerms luckPerms = mock(LuckPerms.class);
        UserManager userManager = mock(UserManager.class);
        User user = mock(User.class);
        IllegalStateException controllerFailure = new IllegalStateException("controller unavailable");
        when(cloudApi.player()).thenReturn(playerApi);
        when(luckPerms.getEventBus()).thenReturn(mock(EventBus.class));
        when(luckPerms.getUserManager()).thenReturn(userManager);
        when(userManager.getUser(playerId)).thenReturn(user);
        when(user.getUniqueId()).thenReturn(playerId);
        when(user.getPrimaryGroup()).thenReturn("default");
        when(playerApi.find(playerId)).thenReturn(CompletableFuture.failedFuture(controllerFailure));
        List<String> loggedMessages = new ArrayList<>();
        List<Throwable> loggedCauses = new ArrayList<>();
        FailureLog failureLog = (message, cause) -> {
            loggedMessages.add(message);
            loggedCauses.add(cause);
        };
        LuckPermsPrimaryGroupSynchronizer synchronizer = new LuckPermsPrimaryGroupSynchronizer(
                cloudApi, luckPerms, this, ignored -> Optional.of(mock(ProxyPlayer.class)), failureLog);
        synchronizer.start();

        synchronizer.startSynchronizing(playerId);

        assertEquals(List.of("Failed to synchronize the LuckPerms primary group of " + playerId), loggedMessages);
        // The failure arrives wrapped by the future chain.
        assertSame(controllerFailure, loggedCauses.get(0).getCause());
    }

    @Test
    @SuppressWarnings("unchecked") // ArgumentCaptor.forClass(Consumer.class) captures a raw Consumer
    void groupChangeDuringAFailedStore_isStoredAfterIt() {
        UUID playerId = UUID.randomUUID();
        CloudApi cloudApi = mock(CloudApi.class);
        PlayerApi playerApi = mock(PlayerApi.class);
        LuckPerms luckPerms = mock(LuckPerms.class);
        EventBus eventBus = mock(EventBus.class);
        UserManager userManager = mock(UserManager.class);
        User user = mock(User.class);
        CloudPlayer cloudPlayer = mock(CloudPlayer.class);
        UserDataRecalculateEvent event = mock(UserDataRecalculateEvent.class);
        CompletableFuture<Map<String, String>> failingStore = new CompletableFuture<>();
        when(cloudApi.player()).thenReturn(playerApi);
        when(luckPerms.getEventBus()).thenReturn(eventBus);
        when(luckPerms.getUserManager()).thenReturn(userManager);
        when(userManager.getUser(playerId)).thenReturn(user);
        when(user.getUniqueId()).thenReturn(playerId);
        when(user.getPrimaryGroup()).thenReturn("default");
        when(event.getUser()).thenReturn(user);
        when(cloudPlayer.getProperties()).thenReturn(Map.of());
        when(playerApi.find(playerId)).thenReturn(CompletableFuture.completedFuture(Optional.of(cloudPlayer)));
        when(playerApi.updatePlayerProperty(playerId, PRIMARY_GROUP_PROPERTY, "default")).thenReturn(failingStore);
        when(playerApi.updatePlayerProperty(playerId, PRIMARY_GROUP_PROPERTY, "admin"))
                .thenReturn(CompletableFuture.completedFuture(Map.of()));
        LuckPermsPrimaryGroupSynchronizer synchronizer = new LuckPermsPrimaryGroupSynchronizer(
                cloudApi, luckPerms, this, ignored -> Optional.of(mock(ProxyPlayer.class)), (message, cause) -> {});
        synchronizer.start();
        ArgumentCaptor<Consumer<UserDataRecalculateEvent>> recalculation = ArgumentCaptor.forClass(Consumer.class);
        verify(eventBus).subscribe(eq(this), eq(UserDataRecalculateEvent.class), recalculation.capture());

        synchronizer.startSynchronizing(playerId);
        when(user.getPrimaryGroup()).thenReturn("admin");
        recalculation.getValue().accept(event);
        verify(playerApi, never()).updatePlayerProperty(playerId, PRIMARY_GROUP_PROPERTY, "admin");
        failingStore.completeExceptionally(new IllegalStateException("controller unavailable"));

        verify(playerApi).updatePlayerProperty(playerId, PRIMARY_GROUP_PROPERTY, "admin");
    }

    @Test
    @SuppressWarnings("unchecked") // ArgumentCaptor.forClass(Consumer.class) captures a raw Consumer
    void groupChangedBackDuringAStore_isStoredAgainAfterIt() {
        UUID playerId = UUID.randomUUID();
        CloudApi cloudApi = mock(CloudApi.class);
        PlayerApi playerApi = mock(PlayerApi.class);
        LuckPerms luckPerms = mock(LuckPerms.class);
        EventBus eventBus = mock(EventBus.class);
        UserManager userManager = mock(UserManager.class);
        User user = mock(User.class);
        CloudPlayer cloudPlayer = mock(CloudPlayer.class);
        UserDataRecalculateEvent event = mock(UserDataRecalculateEvent.class);
        CompletableFuture<Map<String, String>> slowStore = new CompletableFuture<>();
        when(cloudApi.player()).thenReturn(playerApi);
        when(luckPerms.getEventBus()).thenReturn(eventBus);
        when(luckPerms.getUserManager()).thenReturn(userManager);
        when(userManager.getUser(playerId)).thenReturn(user);
        when(user.getUniqueId()).thenReturn(playerId);
        when(user.getPrimaryGroup()).thenReturn("admin");
        when(event.getUser()).thenReturn(user);
        when(cloudPlayer.getProperties()).thenReturn(Map.of());
        when(playerApi.find(playerId)).thenReturn(CompletableFuture.completedFuture(Optional.of(cloudPlayer)));
        when(playerApi.updatePlayerProperty(playerId, PRIMARY_GROUP_PROPERTY, "admin"))
                .thenReturn(CompletableFuture.completedFuture(Map.of()));
        when(playerApi.updatePlayerProperty(playerId, PRIMARY_GROUP_PROPERTY, "default")).thenReturn(slowStore);
        LuckPermsPrimaryGroupSynchronizer synchronizer = new LuckPermsPrimaryGroupSynchronizer(
                cloudApi, luckPerms, this, ignored -> Optional.of(mock(ProxyPlayer.class)), (message, cause) -> {});
        synchronizer.start();
        ArgumentCaptor<Consumer<UserDataRecalculateEvent>> recalculation = ArgumentCaptor.forClass(Consumer.class);
        verify(eventBus).subscribe(eq(this), eq(UserDataRecalculateEvent.class), recalculation.capture());

        synchronizer.startSynchronizing(playerId);
        when(user.getPrimaryGroup()).thenReturn("default");
        recalculation.getValue().accept(event);
        // Back to the group stored first, while the store of the other group still runs.
        when(user.getPrimaryGroup()).thenReturn("admin");
        recalculation.getValue().accept(event);
        slowStore.complete(Map.of());

        verify(playerApi, times(2)).updatePlayerProperty(playerId, PRIMARY_GROUP_PROPERTY, "admin");
    }

    @Test
    void rejoinDuringAStore_storesTheNewGroupAfterIt() {
        UUID playerId = UUID.randomUUID();
        CloudApi cloudApi = mock(CloudApi.class);
        PlayerApi playerApi = mock(PlayerApi.class);
        LuckPerms luckPerms = mock(LuckPerms.class);
        UserManager userManager = mock(UserManager.class);
        User user = mock(User.class);
        CloudPlayer cloudPlayer = mock(CloudPlayer.class);
        CompletableFuture<Map<String, String>> slowStore = new CompletableFuture<>();
        when(cloudApi.player()).thenReturn(playerApi);
        when(luckPerms.getEventBus()).thenReturn(mock(EventBus.class));
        when(luckPerms.getUserManager()).thenReturn(userManager);
        when(userManager.getUser(playerId)).thenReturn(user);
        when(user.getUniqueId()).thenReturn(playerId);
        when(user.getPrimaryGroup()).thenReturn("default");
        when(cloudPlayer.getProperties()).thenReturn(Map.of());
        when(playerApi.find(playerId)).thenReturn(CompletableFuture.completedFuture(Optional.of(cloudPlayer)));
        when(playerApi.updatePlayerProperty(playerId, PRIMARY_GROUP_PROPERTY, "default")).thenReturn(slowStore);
        when(playerApi.updatePlayerProperty(playerId, PRIMARY_GROUP_PROPERTY, "admin"))
                .thenReturn(CompletableFuture.completedFuture(Map.of()));
        LuckPermsPrimaryGroupSynchronizer synchronizer = new LuckPermsPrimaryGroupSynchronizer(
                cloudApi, luckPerms, this, ignored -> Optional.of(mock(ProxyPlayer.class)), (message, cause) -> {});
        synchronizer.start();

        synchronizer.startSynchronizing(playerId);
        synchronizer.stopSynchronizing(playerId);
        when(user.getPrimaryGroup()).thenReturn("admin");
        synchronizer.startSynchronizing(playerId);
        verify(playerApi, never()).updatePlayerProperty(playerId, PRIMARY_GROUP_PROPERTY, "admin");
        slowStore.complete(Map.of());

        verify(playerApi).updatePlayerProperty(playerId, PRIMARY_GROUP_PROPERTY, "admin");
    }
}
