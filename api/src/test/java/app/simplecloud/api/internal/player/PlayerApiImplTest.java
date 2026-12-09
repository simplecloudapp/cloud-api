package app.simplecloud.api.internal.player;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import app.simplecloud.api.CloudApiException;
import app.simplecloud.api.internal.ApiContext;
import app.simplecloud.api.internal.nats.FakeNatsConnection;
import app.simplecloud.api.internal.server.ServerApiImpl;
import app.simplecloud.api.player.CloudPlayer;
import app.simplecloud.api.player.CloudPlayer.ConnectResult;
import app.simplecloud.api.player.ConnectOutcome;
import app.simplecloud.api.player.ConnectStatus;
import app.simplecloud.api.player.ConnectTarget;
import app.simplecloud.api.player.ServerSelectionMode;
import app.simplecloud.api.support.ControllerServer;
import app.simplecloud.api.support.TestContexts;
import app.simplecloud.api.web.apis.PlayersApi;
import build.buf.gen.simplecloud.player.v2.ConnectPlayerRequest;
import build.buf.gen.simplecloud.player.v2.ConnectPlayerResponse;
import com.google.gson.JsonObject;
import io.nats.client.Connection;
import io.nats.client.Message;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletionException;

class PlayerApiImplTest {

    private static final UUID PLAYER_ID = UUID.fromString("11111111-1111-1111-1111-111111111111");
    private static final String CONNECT = "/v0/players/connect";
    private static final String CONNECT_SUBJECT = TestContexts.NETWORK_ID + ".player." + PLAYER_ID + ".connect";

    private final ControllerServer controller = ControllerServer.start();
    private final PlayerApiImpl api = api(null);

    @AfterEach
    void stopController() {
        controller.close();
    }

    @Test
    void findsPlayerByName() {
        controller.on("GET", "/v0/players/name", "{\"id\":\"" + PLAYER_ID + "\",\"name\":\"Steve\",\"online\":true}");

        CloudPlayer player = api.find("Steve").join().orElseThrow();

        assertEquals(PLAYER_ID, player.getUniqueId());
        assertEquals("Steve", controller.onlyRequest("GET", "/v0/players/name").query("name"));
    }

    @Test
    void unknownPlayerIsEmpty() {
        controller.on("GET", "/v0/players/id", 404, "{\"error\":\"player not found\"}");

        assertEquals(Optional.empty(), api.find(PLAYER_ID).join());
    }

    @Test
    void onlinePlayerCountOfAGroupSumsItsServers() {
        controller.on("GET", "/v0/servers", "{\"servers\":[" + lobbyServer(1, 3) + "," + lobbyServer(2, 4) + "]}");

        assertEquals(7, api.getOnlinePlayerCount("lobby").join());
        assertEquals("lobby", controller.onlyRequest("GET", "/v0/servers").query("name"));
    }

    @Test
    void namesLongerThanMinecraftAllowsAreNotLookedUp() {
        assertEquals(Optional.empty(), api.find("ThisNameIsTooLongForMinecraft").join());
        assertTrue(controller.requests().isEmpty());
    }

    @Test
    void connectToRegisteredServerNameAsksOnlyThePlayersProxy() {
        List<String> subjects = new ArrayList<>();
        List<ConnectPlayerRequest> requests = new ArrayList<>();
        PlayerApiImpl proxyApi = api(FakeNatsConnection.answering((subject, data, timeout) -> {
                    subjects.add(subject);
                    requests.add(ConnectPlayerRequest.parseFrom(data));
                    return proxyAnswer(build.buf.gen.simplecloud.player.v2.ConnectResult.CONNECT_RESULT_SUCCESS);
                })
                .connection());

        ConnectOutcome outcome = proxyApi.connectTo(PLAYER_ID, ConnectTarget.registeredServerName("lobby"))
                .join();

        assertEquals(ConnectOutcome.of(ConnectStatus.SUCCESS, null), outcome);
        assertEquals(List.of(CONNECT_SUBJECT), subjects);
        assertEquals("lobby", requests.get(0).getServerName());
        assertEquals(PLAYER_ID.toString(), requests.get(0).getPlayerId());
        assertTrue(controller.requests().isEmpty());
    }

    @ParameterizedTest
    @CsvSource({
        "CONNECT_RESULT_SUCCESS, SUCCESS",
        "CONNECT_RESULT_ALREADY_CONNECTED, ALREADY_CONNECTED",
        "CONNECT_RESULT_SERVER_NOT_FOUND, SERVER_NOT_REGISTERED",
        "CONNECT_RESULT_FAILED, FAILED",
        "CONNECT_RESULT_UNSPECIFIED, FAILED",
    })
    void connectToRegisteredServerNameMapsTheProxyResult(
            build.buf.gen.simplecloud.player.v2.ConnectResult proxyResult, ConnectStatus expected) {
        PlayerApiImpl proxyApi = api(answeringProxy(proxyResult));

        ConnectOutcome outcome = proxyApi.connectTo(PLAYER_ID, ConnectTarget.registeredServerName("lobby"))
                .join();

        assertEquals(expected, outcome.status());
    }

    @Test
    void connectToRegisteredServerNameFailsAsUnavailableWithoutProxyAnswer() {
        PlayerApiImpl proxyApi = api(
                FakeNatsConnection.answering((subject, data, timeout) -> null).connection());

        CloudApiException failure = connectFailure(proxyApi, ConnectTarget.registeredServerName("lobby"));

        assertEquals(CloudApiException.Reason.UNAVAILABLE, failure.getReason());
    }

    @Test
    void connectToRegisteredServerNameFailsAsUnknownOnUnreadableProxyAnswer() {
        byte[] notAProtobufMessage = {(byte) 0xff};
        PlayerApiImpl proxyApi = api(
                FakeNatsConnection.answering((subject, data, timeout) -> FakeNatsConnection.reply(notAProtobufMessage))
                        .connection());

        CloudApiException failure = connectFailure(proxyApi, ConnectTarget.registeredServerName("lobby"));

        assertEquals(CloudApiException.Reason.UNKNOWN, failure.getReason());
    }

    @Test
    @SuppressWarnings("removal")
    void connectDirectReportsAMissingProxyAnswerAsConnectionFailed() {
        PlayerApiImpl proxyApi = api(
                FakeNatsConnection.answering((subject, data, timeout) -> null).connection());

        assertEquals(
                ConnectResult.CONNECTION_FAILED,
                proxyApi.connectDirect(PLAYER_ID, "lobby-1").join());
    }

    @Test
    void connectToSendsTheControllerOnlyTheTargetsField() {
        controller.on("POST", CONNECT, "{\"success\":true,\"result\":\"SUCCESS\"}");

        JsonObject byServerId = connectRequest(ConnectTarget.serverId("server-1"));
        JsonObject byServerName = connectRequest(ConnectTarget.serverName("lobby-1"));
        JsonObject byGroupId = connectRequest(ConnectTarget.groupId("group-1", ServerSelectionMode.RANDOM));
        JsonObject byPersistentServerId = connectRequest(ConnectTarget.persistentServerId("persistent-1"));

        assertEquals(1, byServerId.size());
        assertEquals("server-1", byServerId.get("server_id").getAsString());
        assertEquals(1, byServerName.size());
        assertEquals("lobby-1", byServerName.get("server_name").getAsString());
        assertEquals(2, byGroupId.size());
        assertEquals("group-1", byGroupId.get("server_group_id").getAsString());
        assertEquals("RANDOM", byGroupId.get("selection_mode").getAsString());
        assertEquals(1, byPersistentServerId.size());
        assertEquals(
                "persistent-1", byPersistentServerId.get("persistent_server_id").getAsString());
    }

    @Test
    void connectToReturnsTheServerTheControllerChose() {
        controller.on("POST", CONNECT, "{\"success\":true,\"result\":\"SUCCESS\",\"server_name\":\"lobby-2\"}");

        ConnectOutcome outcome =
                api.connectTo(PLAYER_ID, ConnectTarget.groupName("lobby")).join();

        assertEquals(ConnectOutcome.of(ConnectStatus.SUCCESS, "lobby-2"), outcome);
        assertEquals(
                PLAYER_ID.toString(), controller.onlyRequest("POST", CONNECT).query("player_id"));
    }

    @ParameterizedTest
    @CsvSource({
        "SUCCESS, SUCCESS",
        "ALREADY_CONNECTED, ALREADY_CONNECTED",
        "NO_SERVER_AVAILABLE, NO_SERVER_AVAILABLE",
        "SERVER_NOT_FOUND, SERVER_NOT_REGISTERED",
        "FAILED, FAILED",
    })
    void connectToMapsTheControllerResult(String controllerResult, ConnectStatus expected) {
        controller.on("POST", CONNECT, "{\"success\":true,\"result\":\"" + controllerResult + "\"}");

        ConnectOutcome outcome =
                api.connectTo(PLAYER_ID, ConnectTarget.serverName("lobby-1")).join();

        assertEquals(expected, outcome.status());
    }

    @Test
    void connectToReportsOfflinePlayer() {
        controller.on("POST", CONNECT, 404, "{\"error\":\"Player is not online\"}");

        ConnectOutcome outcome =
                api.connectTo(PLAYER_ID, ConnectTarget.serverName("lobby-1")).join();

        assertEquals(ConnectOutcome.of(ConnectStatus.PLAYER_NOT_ONLINE, null), outcome);
    }

    @Test
    void connectToReportsUnknownTarget() {
        controller.on("POST", CONNECT, 404, "{\"error\":\"Server not found\"}");

        ConnectOutcome outcome =
                api.connectTo(PLAYER_ID, ConnectTarget.serverName("lobby-1")).join();

        assertEquals(ConnectOutcome.of(ConnectStatus.TARGET_NOT_FOUND, null), outcome);
    }

    @Test
    void connectToFailsAsUnknownWithoutControllerResult() {
        controller.on("POST", CONNECT, "{\"success\":true}");

        CloudApiException failure = connectFailure(api, ConnectTarget.serverName("lobby-1"));

        assertEquals(CloudApiException.Reason.UNKNOWN, failure.getReason());
    }

    @Test
    void connectToFailsAsUnknownOnAControllerResultThisVersionDoesntKnow() {
        controller.on("POST", CONNECT, "{\"success\":false,\"result\":\"CANCELLED\"}");

        CloudApiException failure = connectFailure(api, ConnectTarget.serverName("lobby-1"));

        assertEquals(CloudApiException.Reason.UNKNOWN, failure.getReason());
    }

    @Test
    void connectToRejectsTargetsNotMadeByTheFactoryMethods() {
        ConnectTarget pluginTarget = new ConnectTarget() {};

        CloudApiException failure = connectFailure(api, pluginTarget);

        assertEquals(CloudApiException.Reason.INVALID_REQUEST, failure.getReason());
        assertTrue(controller.requests().isEmpty());
    }

    @Test
    @SuppressWarnings("removal")
    void connectToGroupSendsTheGroupNameAndRandomSelectionByDefault() {
        controller.on("POST", CONNECT, "{\"success\":true,\"result\":\"SUCCESS\"}");

        assertEquals(
                ConnectResult.SUCCESS,
                api.connectToGroup(PLAYER_ID, "lobby", null).join());

        JsonObject request = controller.onlyRequest("POST", CONNECT).json();
        assertEquals("lobby", request.get("server_group_name").getAsString());
        assertFalse(request.has("server_group_id"));
        assertEquals("RANDOM", request.get("selection_mode").getAsString());
    }

    @ParameterizedTest
    @CsvSource({
        "NO_SERVER_AVAILABLE, SERVER_NOT_FOUND",
        "SERVER_NOT_FOUND, SERVER_NOT_FOUND",
        "ALREADY_CONNECTED, ALREADY_CONNECTED",
        "FAILED, CONNECTION_FAILED",
    })
    @SuppressWarnings("removal")
    void deprecatedConnectsAnswerOnlyTheReleasedResults(String controllerResult, ConnectResult expected) {
        controller.on("POST", CONNECT, "{\"success\":true,\"result\":\"" + controllerResult + "\"}");

        assertEquals(
                expected,
                api.connectToPersistentServer(PLAYER_ID, "persistent-1").join());
    }

    @Test
    @SuppressWarnings("removal")
    void deprecatedConnectsReportOfflinePlayerAsNotFound() {
        controller.on("POST", CONNECT, 404, "{\"error\":\"Player is not online\"}");

        assertEquals(
                ConnectResult.PLAYER_NOT_FOUND,
                api.connectToGroup(PLAYER_ID, "lobby").join());
    }

    @Test
    void kickingAnOfflinePlayerReturnsFalse() {
        controller.on("POST", "/v0/players/kick", 404, "{\"error\":\"Player is not online\"}");

        assertFalse(api.kick(PLAYER_ID, null).join());
    }

    private JsonObject connectRequest(ConnectTarget target) {
        int requestsBefore = controller.requests("POST", CONNECT).size();
        api.connectTo(PLAYER_ID, target).join();
        return controller.requests("POST", CONNECT).get(requestsBefore).json();
    }

    private static CloudApiException connectFailure(PlayerApiImpl playerApi, ConnectTarget target) {
        CompletionException error = assertThrows(
                CompletionException.class,
                () -> playerApi.connectTo(PLAYER_ID, target).join());
        return assertInstanceOf(CloudApiException.class, error.getCause());
    }

    private static Connection answeringProxy(build.buf.gen.simplecloud.player.v2.ConnectResult result) {
        return FakeNatsConnection.answering((subject, data, timeout) -> proxyAnswer(result))
                .connection();
    }

    private static Message proxyAnswer(build.buf.gen.simplecloud.player.v2.ConnectResult result) {
        return FakeNatsConnection.reply(
                ConnectPlayerResponse.newBuilder().setResult(result).build().toByteArray());
    }

    private static String lobbyServer(int numericalId, int playerCount) {
        return "{\"server_id\":\"server-" + numericalId + "\",\"numerical_id\":" + numericalId
                + ",\"player_count\":" + playerCount + ",\"state\":\"AVAILABLE\""
                + ",\"server_group_id\":\"group-1\",\"server_group\":{\"id\":\"group-1\",\"name\":\"lobby\"}"
                + ",\"created_at\":\"2026-01-01T00:00:00Z\",\"updated_at\":\"2026-01-01T00:00:00Z\"}";
    }

    private PlayerApiImpl api(Connection natsConnection) {
        ApiContext context = TestContexts.create(controller);
        return new PlayerApiImpl(context, natsConnection, new ServerApiImpl(context), context.api(PlayersApi::new));
    }
}
