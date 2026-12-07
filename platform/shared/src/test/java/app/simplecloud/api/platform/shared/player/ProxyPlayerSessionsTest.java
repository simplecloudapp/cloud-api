package app.simplecloud.api.platform.shared.player;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import app.simplecloud.api.internal.integration.player.LoginResult;
import app.simplecloud.api.internal.integration.player.PlayerLogin;
import app.simplecloud.api.internal.integration.player.PlayerSessionReporter;
import app.simplecloud.api.internal.integration.presence.ProxyPresenceTracker;
import app.simplecloud.api.platform.shared.luckperms.LuckPermsSynchronizer;
import app.simplecloud.api.player.PlayerClientSettings;
import java.net.InetSocketAddress;
import java.time.Duration;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class ProxyPlayerSessionsTest {

    private static final InetSocketAddress ADDRESS = new InetSocketAddress("127.0.0.1", 25565);
    private static final PlayerClientSettings SETTINGS = new PlayerClientSettings(
            PlayerClientSettings.ChatMode.ENABLED,
            "de_DE",
            PlayerClientSettings.MainHand.RIGHT,
            10,
            true,
            true,
            List.of());

    private static final Object CONNECTION = new Object();

    private final UUID playerId = UUID.randomUUID();
    private final PlayerSessionReporter reporter = mock(PlayerSessionReporter.class);
    private final ProxyPresenceTracker presence = new ProxyPresenceTracker("proxy-1");
    private final LuckPermsSynchronizer luckPerms = mock(LuckPermsSynchronizer.class);
    private final CompletableFuture<LoginResult> loginReport = new CompletableFuture<>();
    private ProxyPlayerSessions sessions;

    @BeforeEach
    void setUp() {
        when(reporter.reportLogin(any())).thenReturn(loginReport);
        when(reporter.reportDisconnect(any())).thenReturn(CompletableFuture.completedFuture(null));
        when(reporter.reportServerSwitch(any(), anyString())).thenReturn(CompletableFuture.completedFuture(null));
        when(reporter.reportClientSettings(anyString(), any())).thenReturn(CompletableFuture.completedFuture(null));
        sessions = sessions("proxy-1", Duration.ofSeconds(5));
    }

    @Test
    void loginReportsThePlayerOnThisProxy() {
        sessions.login(player(Locale.GERMANY), CONNECTION, () -> null);

        verify(reporter)
                .reportLogin(new PlayerLogin(
                        playerId,
                        "Player",
                        "Display",
                        "proxy-1",
                        ProxyPlayerSessions.hashAddress(ADDRESS),
                        "de_DE",
                        767,
                        true,
                        "texture"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", " "})
    void loginWithoutLocaleOrProxyNameUsesDefaults(String proxyName) {
        sessions(proxyName, Duration.ofSeconds(5)).login(player(null), CONNECTION, () -> null);

        verify(reporter)
                .reportLogin(new PlayerLogin(
                        playerId,
                        "Player",
                        "Display",
                        "unknown",
                        ProxyPlayerSessions.hashAddress(ADDRESS),
                        "en_US",
                        767,
                        true,
                        "texture"));
    }

    @Test
    void successfulLoginCompletesAfterTheControllerRegisteredTheSession() {
        CompletableFuture<Void> login = sessions.login(player(Locale.GERMANY), CONNECTION, () -> null);
        assertFalse(login.isDone());
        verifyNoInteractions(luckPerms);

        loginReport.complete(LoginResult.success("session-1"));

        assertTrue(login.isDone());
        assertEquals("session-1", presence.getSessionId(playerId.toString()));
        verify(luckPerms).synchronize(playerId);
    }

    @Test
    void rejectedLoginCompletesWithoutASession() {
        CompletableFuture<Void> login = sessions.login(player(Locale.GERMANY), CONNECTION, () -> null);

        loginReport.complete(LoginResult.failure("Request timeout"));

        assertTrue(login.isDone());
        assertFalse(login.isCompletedExceptionally());
        assertNull(presence.getSessionId(playerId.toString()));
        verifyNoInteractions(luckPerms);
    }

    @Test
    void failedLoginReportCompletesWithoutASession() {
        CompletableFuture<Void> login = sessions.login(player(Locale.GERMANY), CONNECTION, () -> null);

        loginReport.completeExceptionally(new IllegalStateException("Disconnected"));

        assertTrue(login.isDone());
        assertFalse(login.isCompletedExceptionally());
        assertNull(presence.getSessionId(playerId.toString()));
        verifyNoInteractions(luckPerms);
    }

    @Test
    void loginIsReleasedWhenTheControllerDoesNotAnswer() throws Exception {
        CompletableFuture<Void> login =
                sessions("proxy-1", Duration.ofMillis(10)).login(player(Locale.GERMANY), CONNECTION, () -> null);

        login.get(1, TimeUnit.SECONDS);

        verifyNoInteractions(luckPerms);
    }

    @Test
    void clientSettingsSentBeforeTheSessionAreSentOnceItIsRegistered() {
        sessions.login(player(Locale.GERMANY), CONNECTION, () -> SETTINGS);

        sessions.clientSettingsChanged(playerId, "Player", SETTINGS);
        verify(reporter, never()).reportClientSettings(anyString(), any());
        loginReport.complete(LoginResult.success("session-1"));

        verify(reporter).reportClientSettings("session-1", SETTINGS);
    }

    @Test
    void loginWithoutClientSettingsSendsNone() {
        sessions.login(player(Locale.GERMANY), CONNECTION, () -> null);

        loginReport.complete(LoginResult.success("session-1"));

        verify(reporter, never()).reportClientSettings(anyString(), any());
    }

    @Test
    void clientSettingsChangeIsForwardedWithTheSession() {
        sessions.login(player(Locale.GERMANY), CONNECTION, () -> null);
        loginReport.complete(LoginResult.success("session-1"));

        sessions.clientSettingsChanged(playerId, "Player", SETTINGS);

        verify(reporter).reportClientSettings("session-1", SETTINGS);
    }

    @Test
    void disconnectReportsAndForgetsThePlayer() {
        sessions.login(player(Locale.GERMANY), CONNECTION, () -> null);
        loginReport.complete(LoginResult.success("session-1"));

        sessions.disconnect(playerId, "Player", CONNECTION);

        verify(reporter).reportDisconnect(playerId);
        verify(luckPerms).forget(playerId);
        assertNull(presence.getSessionId(playerId.toString()));
        sessions.clientSettingsChanged(playerId, "Player", SETTINGS);
        verify(reporter, never()).reportClientSettings(anyString(), any());
    }

    @Test
    void failedDisconnectReportStillForgetsThePlayer() {
        when(reporter.reportDisconnect(playerId))
                .thenReturn(CompletableFuture.failedFuture(new IllegalStateException()));
        sessions.login(player(Locale.GERMANY), CONNECTION, () -> null);
        loginReport.complete(LoginResult.success("session-1"));

        sessions.disconnect(playerId, "Player", CONNECTION);

        verify(luckPerms).forget(playerId);
        assertNull(presence.getSessionId(playerId.toString()));
    }

    @Test
    void disconnectOfAConnectionThatNeverLoggedInIsIgnored() {
        sessions.login(player(Locale.GERMANY), CONNECTION, () -> null);
        loginReport.complete(LoginResult.success("session-1"));

        sessions.disconnect(playerId, "Player", new Object());

        verify(reporter, never()).reportDisconnect(any());
        verify(luckPerms, never()).forget(any());
        assertEquals("session-1", presence.getSessionId(playerId.toString()));
    }

    @Test
    void disconnectOfAReplacedConnectionKeepsTheNewSession() {
        Object newConnection = new Object();
        sessions.login(player(Locale.GERMANY), CONNECTION, () -> null);
        sessions.login(player(Locale.GERMANY), newConnection, () -> null);
        loginReport.complete(LoginResult.success("session-2"));

        sessions.disconnect(playerId, "Player", CONNECTION);

        verify(reporter, never()).reportDisconnect(any());
        assertEquals("session-2", presence.getSessionId(playerId.toString()));
    }

    @Test
    void disconnectIsReportedAfterThePendingLogin() {
        sessions.login(player(Locale.GERMANY), CONNECTION, () -> null);

        sessions.disconnect(playerId, "Player", CONNECTION);
        verify(reporter, never()).reportDisconnect(any());
        loginReport.complete(LoginResult.success("session-1"));

        verify(reporter).reportDisconnect(playerId);
        assertNull(presence.getSessionId(playerId.toString()));
        verify(luckPerms, never()).synchronize(any());
    }

    @Test
    void loginAfterAQuickRejoinWaitsForTheOldDisconnect() {
        CompletableFuture<Void> disconnectReport = new CompletableFuture<>();
        when(reporter.reportDisconnect(playerId)).thenReturn(disconnectReport);
        sessions.login(player(Locale.GERMANY), CONNECTION, () -> null);
        loginReport.complete(LoginResult.success("session-1"));
        sessions.disconnect(playerId, "Player", CONNECTION);

        sessions.login(player(Locale.GERMANY), new Object(), () -> null);
        verify(reporter, times(1)).reportLogin(any());
        disconnectReport.complete(null);

        verify(reporter, times(2)).reportLogin(any());
    }

    @Test
    void addressHashIsTheSameForEveryPortOfAnAddress() {
        String hash = ProxyPlayerSessions.hashAddress(ADDRESS);

        assertEquals(hash, ProxyPlayerSessions.hashAddress(new InetSocketAddress("127.0.0.1", 40000)));
        assertNotEquals(hash, ProxyPlayerSessions.hashAddress(new InetSocketAddress("127.0.0.2", 25565)));
        assertEquals(64, hash.length());
    }

    @Test
    void serverSwitchIsReported() {
        sessions.serverSwitched(playerId, "Player", "lobby-1");

        verify(reporter).reportServerSwitch(playerId, "lobby-1");
    }

    @Test
    void serverSwitchIsReportedAfterThePendingLogin() {
        sessions.login(player(Locale.GERMANY), CONNECTION, () -> null);

        sessions.serverSwitched(playerId, "Player", "lobby-1");
        verify(reporter, never()).reportServerSwitch(any(), anyString());
        loginReport.complete(LoginResult.success("session-1"));

        verify(reporter).reportServerSwitch(playerId, "lobby-1");
    }

    @Test
    void serverSwitchesAreReportedInOrder() {
        CompletableFuture<Void> firstSwitch = new CompletableFuture<>();
        when(reporter.reportServerSwitch(playerId, "lobby-1")).thenReturn(firstSwitch);

        sessions.serverSwitched(playerId, "Player", "lobby-1");
        sessions.serverSwitched(playerId, "Player", "game-1");
        verify(reporter, never()).reportServerSwitch(playerId, "game-1");
        firstSwitch.complete(null);

        verify(reporter).reportServerSwitch(playerId, "game-1");
    }

    @Test
    void shutdownWaitsForThePendingDisconnectReport() {
        CompletableFuture<Void> disconnectReport = new CompletableFuture<>();
        when(reporter.reportDisconnect(playerId)).thenReturn(disconnectReport);
        sessions.login(player(Locale.GERMANY), CONNECTION, () -> null);
        loginReport.complete(LoginResult.success("session-1"));
        sessions.disconnect(playerId, "Player", CONNECTION);
        CompletableFuture.delayedExecutor(100, TimeUnit.MILLISECONDS).execute(() -> disconnectReport.complete(null));

        sessions.awaitPendingReports(Duration.ofSeconds(5));

        assertTrue(disconnectReport.isDone());
    }

    @Test
    void shutdownStopsWaitingForAnUnansweredReportAfterTheTimeout() {
        when(reporter.reportDisconnect(playerId)).thenReturn(new CompletableFuture<>());
        sessions.login(player(Locale.GERMANY), CONNECTION, () -> null);
        loginReport.complete(LoginResult.success("session-1"));
        sessions.disconnect(playerId, "Player", CONNECTION);

        assertTimeoutPreemptively(
                Duration.ofSeconds(2), () -> sessions.awaitPendingReports(Duration.ofMillis(100)));
    }

    private ProxyPlayerSessions sessions(String proxyName, Duration loginWait) {
        return new ProxyPlayerSessions(reporter, presence, proxyName, luckPerms, loginWait);
    }

    private ConnectingPlayer player(Locale locale) {
        return new ConnectingPlayer(playerId, "Player", "Display", ADDRESS, locale, 767, true, "texture");
    }
}
