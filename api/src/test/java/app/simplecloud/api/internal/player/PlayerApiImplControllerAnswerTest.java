package app.simplecloud.api.internal.player;

import app.simplecloud.api.CloudApiException;
import app.simplecloud.api.CloudApiOptions;
import app.simplecloud.api.internal.web.ApiClients;
import app.simplecloud.api.player.ConnectOutcome;
import app.simplecloud.api.player.ConnectStatus;
import app.simplecloud.api.player.ConnectTarget;
import app.simplecloud.api.player.PlayerClientSettings;
import app.simplecloud.api.player.PlayerSession;
import okhttp3.mockwebserver.MockResponse;
import okhttp3.mockwebserver.MockWebServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ForkJoinPool;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Reads controller answers through the generated REST client from a local HTTP server, because how that
 * client treats omitted fields and answers it can't read decides what plugins see.
 */
class PlayerApiImplControllerAnswerTest {

    private static final UUID PLAYER_ID = UUID.fromString("11111111-1111-1111-1111-111111111111");
    private static final ConnectTarget TARGET = ConnectTarget.groupName("lobby");

    private MockWebServer controller;

    @BeforeEach
    void startController() throws IOException {
        controller = new MockWebServer();
        controller.start();
    }

    @AfterEach
    void stopController() throws IOException {
        controller.close();
    }

    @Test
    void connectTo_readsTheControllersResultAndServer() {
        controller.enqueue(jsonAnswer("{\"success\":true,\"result\":\"SUCCESS\",\"server_name\":\"lobby-2\"}"));

        ConnectOutcome outcome = playerApi().connectTo(PLAYER_ID, TARGET).join();

        assertEquals(ConnectOutcome.of(ConnectStatus.SUCCESS, "lobby-2"), outcome);
    }

    @Test
    void connectTo_withResultThisVersionDoesntKnow_failsAsUnknown() {
        controller.enqueue(jsonAnswer("{\"success\":false,\"result\":\"CANCELLED\"}"));

        CloudApiException failure = connectFailure();

        assertEquals(CloudApiException.Reason.UNKNOWN, failure.getReason());
    }

    @Test
    void connectTo_withBrokenOffAnswer_failsAsUnknown() {
        controller.enqueue(jsonAnswer("{\"success\":true,\"result\":"));

        CloudApiException failure = connectFailure();

        assertEquals(CloudApiException.Reason.UNKNOWN, failure.getReason());
    }

    @Test
    void findCurrentSession_readsSettingsAndDefaultsOmittedFields() {
        controller.enqueue(jsonAnswer("""
                {
                  "session": {
                    "id": "session-1",
                    "network_id": "network",
                    "player_id": "11111111-1111-1111-1111-111111111111",
                    "address_hash": "",
                    "login_time": "2026-01-01T00:00:00Z"
                  },
                  "settings": {
                    "chat_mode": "COMMANDS_ONLY",
                    "locale": "",
                    "chat_colors": true,
                    "skin_parts": ["CAPE"]
                  }
                }
                """));

        PlayerSession session = playerApi().findCurrentSession(PLAYER_ID).join().orElseThrow();

        assertEquals("session-1", session.getId());
        assertEquals("network", session.getNetworkId());
        assertEquals(PLAYER_ID, session.getPlayerId());
        assertEquals("2026-01-01T00:00:00Z", session.getLoginTime());
        assertNull(session.getAddressHash());
        assertNull(session.getLogoutTime());
        assertNull(session.getDurationSeconds());
        assertEquals(0, session.getClientVersion());
        assertFalse(session.isOnlineMode());

        PlayerClientSettings settings = session.getClientSettings();
        assertEquals(PlayerClientSettings.ChatMode.COMMANDS_ONLY, settings.getChatMode());
        assertEquals(PlayerClientSettings.MainHand.UNKNOWN, settings.getMainHand());
        assertNull(settings.getLocale());
        assertEquals(0, settings.getViewDistance());
        assertTrue(settings.hasChatColors());
        assertFalse(settings.isClientListingAllowed());
        assertEquals(List.of("CAPE"), settings.getSkinParts());
    }

    private CloudApiException connectFailure() {
        PlayerApiImpl api = playerApi();
        CompletionException error = assertThrows(CompletionException.class, () -> api.connectTo(PLAYER_ID, TARGET).join());
        return assertInstanceOf(CloudApiException.class, error.getCause());
    }

    private PlayerApiImpl playerApi() {
        CloudApiOptions options = CloudApiOptions.builder()
                .controllerUrl(controller.url("/").toString())
                .networkId("network")
                .networkSecret("secret")
                .build();
        return new PlayerApiImpl(options, null, ApiClients.create(options), ForkJoinPool.commonPool());
    }

    private static MockResponse jsonAnswer(String body) {
        return new MockResponse()
                .setHeader("Content-Type", "application/json")
                .setBody(body);
    }
}
