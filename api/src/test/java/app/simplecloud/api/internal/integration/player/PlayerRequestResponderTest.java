package app.simplecloud.api.internal.integration.player;

import app.simplecloud.api.internal.nats.FakeNatsClient;
import app.simplecloud.api.player.CloudPlayer;
import app.simplecloud.api.proxy.ProxyServerNames;
import build.buf.gen.simplecloud.adventure.v1.AdventureComponent;
import build.buf.gen.simplecloud.player.v2.ConnectPlayerRequest;
import build.buf.gen.simplecloud.player.v2.ConnectPlayerResponse;
import build.buf.gen.simplecloud.player.v2.ConnectPlayerToGroupRequest;
import build.buf.gen.simplecloud.player.v2.ConnectResult;
import build.buf.gen.simplecloud.player.v2.KickPlayerRequest;
import build.buf.gen.simplecloud.player.v2.KickPlayerResponse;
import build.buf.gen.simplecloud.player.v2.ServerSelectionMode;
import io.nats.client.Message;
import io.nats.client.impl.NatsMessage;
import net.kyori.adventure.text.Component;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

import static org.junit.jupiter.api.Assertions.*;

@Timeout(5)
class PlayerRequestResponderTest {

    private static final String NETWORK_ID = "test-network";
    private static final String PLAYER_ID = "11111111-1111-1111-1111-111111111111";
    private static final UUID PLAYER_UUID = UUID.fromString(PLAYER_ID);
    private static final String OTHER_PLAYER_ID = "33333333-3333-3333-3333-333333333333";
    private static final UUID OTHER_PLAYER_UUID = UUID.fromString(OTHER_PLAYER_ID);
    private static final String KICK_SUBSCRIPTION = NETWORK_ID + ".player.*.kick";
    private static final String CONNECT_SUBSCRIPTION = NETWORK_ID + ".player.*.connect";
    private static final String SERVER_ID = "22222222-2222-2222-2222-222222222222";
    private static final String UNKNOWN_SERVER_ID = "99999999-9999-9999-9999-999999999999";

    @Test
    void kickRequestForPlayerOnAnotherProxy_isNotAnswered() throws Exception {
        FakeNatsClient natsClient = FakeNatsClient.withoutRequests();
        FakeProxyPlayers proxyPlayers = FakeProxyPlayers.withoutPlayers();
        startRequestResponder(natsClient, proxyPlayers);
        KickPlayerRequest request = KickPlayerRequest.newBuilder().setPlayerId(PLAYER_ID).build();

        natsClient.deliver(KICK_SUBSCRIPTION, kickMessage(PLAYER_ID, request));

        assertEquals(List.of(), proxyPlayers.kicks);
        assertEquals(List.of(), natsClient.published());
    }

    @Test
    void kickRequestWithBlankReason_kicksWithEmptyComponent() throws Exception {
        FakeNatsClient natsClient = FakeNatsClient.withoutRequests();
        FakeProxyPlayers proxyPlayers = FakeProxyPlayers.connected(PLAYER_UUID);
        startRequestResponder(natsClient, proxyPlayers);
        KickPlayerRequest request = KickPlayerRequest.newBuilder()
                .setPlayerId(PLAYER_ID)
                .setReason(AdventureComponent.newBuilder().setJson(" "))
                .build();

        natsClient.deliver(KICK_SUBSCRIPTION, kickMessage(PLAYER_ID, request));

        assertEquals(List.of(new Kick(PLAYER_UUID, Component.empty())), proxyPlayers.kicks);
        assertEquals(List.of(true), publishedKickResults(natsClient));
    }

    @Test
    void kickRequestWithReason_kicksWithDeserializedComponent() throws Exception {
        FakeNatsClient natsClient = FakeNatsClient.withoutRequests();
        FakeProxyPlayers proxyPlayers = FakeProxyPlayers.connected(PLAYER_UUID);
        startRequestResponder(natsClient, proxyPlayers);
        KickPlayerRequest request = KickPlayerRequest.newBuilder()
                .setPlayerId(PLAYER_ID)
                .setReason(AdventureComponent.newBuilder().setJson("{\"text\":\"Maintenance\"}"))
                .build();

        natsClient.deliver(KICK_SUBSCRIPTION, kickMessage(PLAYER_ID, request));

        assertEquals(List.of(new Kick(PLAYER_UUID, Component.text("Maintenance"))), proxyPlayers.kicks);
        assertEquals(List.of(true), publishedKickResults(natsClient));
    }

    @Test
    void connectRequestForPlayerOnAnotherProxy_isNotAnswered() throws Exception {
        FakeNatsClient natsClient = FakeNatsClient.withoutRequests();
        FakeProxyPlayers proxyPlayers = FakeProxyPlayers.withoutPlayers();
        startRequestResponder(natsClient, proxyPlayers);
        ConnectPlayerRequest request = ConnectPlayerRequest.newBuilder()
                .setPlayerId(PLAYER_ID)
                .setServerName("lobby-1")
                .build();

        natsClient.deliver(CONNECT_SUBSCRIPTION, connectMessage(PLAYER_ID, request));

        assertEquals(List.of(), proxyPlayers.connects);
        assertEquals(List.of(), natsClient.published());
    }

    @Test
    void connectRequestForConnectedPlayer_answersWithTheConnectResult() throws Exception {
        FakeNatsClient natsClient = FakeNatsClient.withoutRequests();
        FakeProxyPlayers proxyPlayers = FakeProxyPlayers.connected(PLAYER_UUID);
        startRequestResponder(natsClient, proxyPlayers);
        ConnectPlayerRequest request = ConnectPlayerRequest.newBuilder()
                .setPlayerId(PLAYER_ID)
                .setServerName("lobby-1")
                .build();

        natsClient.deliver(CONNECT_SUBSCRIPTION, connectMessage(PLAYER_ID, request));

        assertEquals(List.of(new Connect(PLAYER_UUID, "lobby-1")), proxyPlayers.connects);
        assertEquals(List.of(ConnectResult.CONNECT_RESULT_SUCCESS), publishedConnectResults(natsClient));
    }

    @Test
    void kickRequest_takesThePlayerFromTheRequestBody() throws Exception {
        FakeNatsClient natsClient = FakeNatsClient.withoutRequests();
        FakeProxyPlayers proxyPlayers = FakeProxyPlayers.connected(PLAYER_UUID, OTHER_PLAYER_UUID);
        startRequestResponder(natsClient, proxyPlayers);
        KickPlayerRequest request = KickPlayerRequest.newBuilder().setPlayerId(PLAYER_ID).build();

        natsClient.deliver(KICK_SUBSCRIPTION, kickMessage(OTHER_PLAYER_ID, request));

        assertEquals(List.of(new Kick(PLAYER_UUID, Component.empty())), proxyPlayers.kicks);
    }

    @Test
    void connectRequest_takesThePlayerFromTheRequestBody() throws Exception {
        FakeNatsClient natsClient = FakeNatsClient.withoutRequests();
        FakeProxyPlayers proxyPlayers = FakeProxyPlayers.connected(PLAYER_UUID, OTHER_PLAYER_UUID);
        startRequestResponder(natsClient, proxyPlayers);
        ConnectPlayerRequest request = ConnectPlayerRequest.newBuilder()
                .setPlayerId(PLAYER_ID)
                .setServerName("lobby-1")
                .build();

        natsClient.deliver(CONNECT_SUBSCRIPTION, connectMessage(OTHER_PLAYER_ID, request));

        assertEquals(List.of(new Connect(PLAYER_UUID, "lobby-1")), proxyPlayers.connects);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "not-a-uuid"})
    void kickRequestWithoutValidPlayerId_answersFailure(String playerId) throws Exception {
        FakeNatsClient natsClient = FakeNatsClient.withoutRequests();
        FakeProxyPlayers proxyPlayers = FakeProxyPlayers.connected(PLAYER_UUID);
        startRequestResponder(natsClient, proxyPlayers);
        KickPlayerRequest request = KickPlayerRequest.newBuilder().setPlayerId(playerId).build();

        natsClient.deliver(KICK_SUBSCRIPTION, kickMessage(PLAYER_ID, request));

        assertEquals(List.of(), proxyPlayers.kicks);
        assertEquals(List.of(false), publishedKickResults(natsClient));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "not-a-uuid"})
    void connectRequestWithoutValidPlayerId_answersConnectionFailed(String playerId) throws Exception {
        FakeNatsClient natsClient = FakeNatsClient.withoutRequests();
        FakeProxyPlayers proxyPlayers = FakeProxyPlayers.connected(PLAYER_UUID);
        startRequestResponder(natsClient, proxyPlayers);
        ConnectPlayerRequest request = ConnectPlayerRequest.newBuilder()
                .setPlayerId(playerId)
                .setServerName("lobby-1")
                .build();

        natsClient.deliver(CONNECT_SUBSCRIPTION, connectMessage(PLAYER_ID, request));

        assertEquals(List.of(), proxyPlayers.connects);
        assertEquals(List.of(ConnectResult.CONNECT_RESULT_FAILED), publishedConnectResults(natsClient));
    }

    @Test
    void connectRequestByIdForPlayerOnAnotherProxy_isNotAnswered() throws Exception {
        FakeNatsClient natsClient = FakeNatsClient.withoutRequests();
        FakeProxyPlayers proxyPlayers = FakeProxyPlayers.withoutPlayers();
        startRequestResponder(natsClient, proxyPlayers);

        natsClient.deliver(CONNECT_SUBSCRIPTION, connectMessage(PLAYER_ID, connectById(SERVER_ID)));

        assertEquals(List.of(), natsClient.published());
    }

    @Test
    void connectRequestById_connectsToTheMappedProxyName() throws Exception {
        FakeNatsClient natsClient = FakeNatsClient.withoutRequests();
        FakeProxyPlayers proxyPlayers = FakeProxyPlayers.connected(PLAYER_UUID);
        startRequestResponder(natsClient, proxyPlayers);

        try (ProxyServerNames.Registration ignored = ProxyServerNames.register(PlayerRequestResponderTest::proxyNameOfServer)) {
            natsClient.deliver(CONNECT_SUBSCRIPTION, connectMessage(PLAYER_ID, connectById(SERVER_ID)));
        }

        assertEquals(List.of(new Connect(PLAYER_UUID, "lobby-1")), proxyPlayers.connects);
        assertEquals(List.of(ConnectResult.CONNECT_RESULT_SUCCESS), publishedConnectResults(natsClient));
    }

    @Test
    void connectRequestByIdUnknownToTheLookup_answersServerNotFound() throws Exception {
        FakeNatsClient natsClient = FakeNatsClient.withoutRequests();
        FakeProxyPlayers proxyPlayers = FakeProxyPlayers.connected(PLAYER_UUID);
        startRequestResponder(natsClient, proxyPlayers);

        try (ProxyServerNames.Registration ignored = ProxyServerNames.register(PlayerRequestResponderTest::proxyNameOfServer)) {
            natsClient.deliver(CONNECT_SUBSCRIPTION, connectMessage(PLAYER_ID, connectById(UNKNOWN_SERVER_ID)));
        }

        assertEquals(List.of(), proxyPlayers.connects);
        assertEquals(List.of(ConnectResult.CONNECT_RESULT_SERVER_NOT_FOUND), publishedConnectResults(natsClient));
    }

    @Test
    void connectRequestByIdWithoutLookup_answersServerNotFound() throws Exception {
        FakeNatsClient natsClient = FakeNatsClient.withoutRequests();
        FakeProxyPlayers proxyPlayers = FakeProxyPlayers.connected(PLAYER_UUID);
        startRequestResponder(natsClient, proxyPlayers);

        natsClient.deliver(CONNECT_SUBSCRIPTION, connectMessage(PLAYER_ID, connectById(SERVER_ID)));

        assertEquals(List.of(), proxyPlayers.connects);
        assertEquals(List.of(ConnectResult.CONNECT_RESULT_SERVER_NOT_FOUND), publishedConnectResults(natsClient));
    }

    @Test
    void connectRequestByIdAndName_usesTheId() throws Exception {
        FakeNatsClient natsClient = FakeNatsClient.withoutRequests();
        FakeProxyPlayers proxyPlayers = FakeProxyPlayers.connected(PLAYER_UUID);
        startRequestResponder(natsClient, proxyPlayers);
        ConnectPlayerRequest request = ConnectPlayerRequest.newBuilder()
                .setPlayerId(PLAYER_ID)
                .setServerId(SERVER_ID)
                .setServerName("lobby-2")
                .build();

        try (ProxyServerNames.Registration ignored = ProxyServerNames.register(PlayerRequestResponderTest::proxyNameOfServer)) {
            natsClient.deliver(CONNECT_SUBSCRIPTION, connectMessage(PLAYER_ID, request));
        }

        assertEquals(List.of(new Connect(PLAYER_UUID, "lobby-1")), proxyPlayers.connects);
    }

    @Test
    void connectRequestByUnknownIdAndName_doesNotFallBackToTheName() throws Exception {
        FakeNatsClient natsClient = FakeNatsClient.withoutRequests();
        FakeProxyPlayers proxyPlayers = FakeProxyPlayers.connected(PLAYER_UUID);
        startRequestResponder(natsClient, proxyPlayers);
        ConnectPlayerRequest request = ConnectPlayerRequest.newBuilder()
                .setPlayerId(PLAYER_ID)
                .setServerId(UNKNOWN_SERVER_ID)
                .setServerName("lobby-2")
                .build();

        try (ProxyServerNames.Registration ignored = ProxyServerNames.register(PlayerRequestResponderTest::proxyNameOfServer)) {
            natsClient.deliver(CONNECT_SUBSCRIPTION, connectMessage(PLAYER_ID, request));
        }

        assertEquals(List.of(), proxyPlayers.connects);
        assertEquals(List.of(ConnectResult.CONNECT_RESULT_SERVER_NOT_FOUND), publishedConnectResults(natsClient));
    }

    @Test
    void connectRequestByNameHoldingAnId_connectsByThatName() throws Exception {
        FakeNatsClient natsClient = FakeNatsClient.withoutRequests();
        FakeProxyPlayers proxyPlayers = FakeProxyPlayers.connected(PLAYER_UUID);
        startRequestResponder(natsClient, proxyPlayers);

        try (ProxyServerNames.Registration ignored = ProxyServerNames.register(PlayerRequestResponderTest::proxyNameOfServer)) {
            natsClient.deliver(CONNECT_SUBSCRIPTION, connectMessage(PLAYER_ID, connectByName(SERVER_ID)));
        }

        assertEquals(List.of(new Connect(PLAYER_UUID, SERVER_ID)), proxyPlayers.connects);
    }

    @Test
    void groupRequestOnTheConnectSubject_connectsByTheGroupName() throws Exception {
        FakeNatsClient natsClient = FakeNatsClient.withoutRequests();
        FakeProxyPlayers proxyPlayers = FakeProxyPlayers.connected(PLAYER_UUID);
        startRequestResponder(natsClient, proxyPlayers);
        // Today's controller sends ConnectPlayerToGroupRequest on the connect subject for group connects.
        // Its selection_mode is field 3 like server_id, but a varint, so it must not become an ID connect.
        ConnectPlayerToGroupRequest groupRequest = ConnectPlayerToGroupRequest.newBuilder()
                .setPlayerId(PLAYER_ID)
                .setGroupName("lobby")
                .setSelectionMode(ServerSelectionMode.SERVER_SELECTION_MODE_MIN_PLAYERS)
                .build();
        Message message = NatsMessage.builder()
                .subject(NETWORK_ID + ".player." + PLAYER_ID + ".connect")
                .replyTo("connect-reply")
                .data(groupRequest.toByteArray())
                .build();

        natsClient.deliver(CONNECT_SUBSCRIPTION, message);

        assertEquals(List.of(new Connect(PLAYER_UUID, "lobby")), proxyPlayers.connects);
    }

    @Test
    void connectRequestWithThrowingLookup_answersConnectionFailed() throws Exception {
        FakeNatsClient natsClient = FakeNatsClient.withoutRequests();
        FakeProxyPlayers proxyPlayers = FakeProxyPlayers.connected(PLAYER_UUID);
        startRequestResponder(natsClient, proxyPlayers);
        ProxyServerNames.Lookup throwingLookup = serverId -> {
            throw new IllegalStateException("lookup failed");
        };

        try (ProxyServerNames.Registration ignored = ProxyServerNames.register(throwingLookup)) {
            natsClient.deliver(CONNECT_SUBSCRIPTION, connectMessage(PLAYER_ID, connectById(SERVER_ID)));
        }

        assertEquals(List.of(), proxyPlayers.connects);
        assertEquals(List.of(ConnectResult.CONNECT_RESULT_FAILED), publishedConnectResults(natsClient));
    }

    @Test
    void connectRequestWithLookupReturningNull_answersConnectionFailed() throws Exception {
        FakeNatsClient natsClient = FakeNatsClient.withoutRequests();
        FakeProxyPlayers proxyPlayers = FakeProxyPlayers.connected(PLAYER_UUID);
        startRequestResponder(natsClient, proxyPlayers);

        try (ProxyServerNames.Registration ignored = ProxyServerNames.register(serverId -> null)) {
            natsClient.deliver(CONNECT_SUBSCRIPTION, connectMessage(PLAYER_ID, connectById(SERVER_ID)));
        }

        assertEquals(List.of(), proxyPlayers.connects);
        assertEquals(List.of(ConnectResult.CONNECT_RESULT_FAILED), publishedConnectResults(natsClient));
    }

    private static void startRequestResponder(FakeNatsClient natsClient, FakeProxyPlayers proxyPlayers) {
        // Runs the kick on the calling thread, so the reply is published before deliver returns.
        PlayerRequestResponder requestResponder = new PlayerRequestResponder(natsClient, NETWORK_ID, Runnable::run, proxyPlayers);
        requestResponder.start();
    }

    private static Message kickMessage(String subjectPlayerId, KickPlayerRequest request) {
        return NatsMessage.builder()
                .subject(NETWORK_ID + ".player." + subjectPlayerId + ".kick")
                .replyTo("kick-reply")
                .data(request.toByteArray())
                .build();
    }

    private static Message connectMessage(String subjectPlayerId, ConnectPlayerRequest request) {
        return NatsMessage.builder()
                .subject(NETWORK_ID + ".player." + subjectPlayerId + ".connect")
                .replyTo("connect-reply")
                .data(request.toByteArray())
                .build();
    }

    private static ConnectPlayerRequest connectByName(String serverName) {
        return ConnectPlayerRequest.newBuilder()
                .setPlayerId(PLAYER_ID)
                .setServerName(serverName)
                .build();
    }

    private static ConnectPlayerRequest connectById(String serverId) {
        return ConnectPlayerRequest.newBuilder()
                .setPlayerId(PLAYER_ID)
                .setServerId(serverId)
                .build();
    }

    private static Optional<String> proxyNameOfServer(String serverId) {
        if (SERVER_ID.equals(serverId)) {
            return Optional.of("lobby-1");
        }
        return Optional.empty();
    }

    private static List<Boolean> publishedKickResults(FakeNatsClient natsClient) throws Exception {
        List<Boolean> results = new ArrayList<>();
        for (Message message : natsClient.published()) {
            assertEquals("kick-reply", message.getSubject());
            KickPlayerResponse response = KickPlayerResponse.parseFrom(message.getData());
            results.add(response.getSuccess());
        }
        return results;
    }

    private static List<ConnectResult> publishedConnectResults(FakeNatsClient natsClient) throws Exception {
        List<ConnectResult> results = new ArrayList<>();
        for (Message message : natsClient.published()) {
            assertEquals("connect-reply", message.getSubject());
            ConnectPlayerResponse response = ConnectPlayerResponse.parseFrom(message.getData());
            results.add(response.getResult());
        }
        return results;
    }

    private record Kick(UUID playerId, Component reason) {
    }

    private record Connect(UUID playerId, String proxyServerName) {
    }

    private static final class FakeProxyPlayers implements ProxyPlayers {

        private final Set<UUID> players;
        private final List<Kick> kicks = new ArrayList<>();
        private final List<Connect> connects = new ArrayList<>();

        private FakeProxyPlayers(Set<UUID> players) {
            this.players = players;
        }

        static FakeProxyPlayers withoutPlayers() {
            return new FakeProxyPlayers(Set.of());
        }

        static FakeProxyPlayers connected(UUID... playerIds) {
            return new FakeProxyPlayers(Set.of(playerIds));
        }

        @Override
        public Optional<ProxyPlayer> findPlayer(UUID playerId) {
            if (!players.contains(playerId)) {
                return Optional.empty();
            }
            return Optional.of(new FakeProxyPlayer(playerId));
        }

        private final class FakeProxyPlayer implements ProxyPlayer {

            private final UUID playerId;

            private FakeProxyPlayer(UUID playerId) {
                this.playerId = playerId;
            }

            @Override
            public void kick(Component reason) {
                kicks.add(new Kick(playerId, reason));
            }

            @Override
            public CompletableFuture<CloudPlayer.ConnectResult> connect(String proxyServerName) {
                connects.add(new Connect(playerId, proxyServerName));
                return CompletableFuture.completedFuture(CloudPlayer.ConnectResult.SUCCESS);
            }
        }
    }
}
