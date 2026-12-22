package app.simplecloud.api.internal.player;

import app.simplecloud.api.CloudApiException;
import app.simplecloud.api.internal.nats.NatsClient;
import app.simplecloud.api.player.ConnectOutcome;
import app.simplecloud.api.player.ConnectStatus;
import build.buf.gen.simplecloud.player.v2.ConnectPlayerRequest;
import build.buf.gen.simplecloud.player.v2.ConnectPlayerResponse;
import com.google.protobuf.InvalidProtocolBufferException;
import io.nats.client.Message;

import java.time.Duration;
import java.util.UUID;

/**
 * Sends connect requests over NATS to the proxy that holds a player, without the controller.
 */
final class ProxyConnectRequester {

    private static final Duration REQUEST_TIMEOUT = Duration.ofSeconds(30);

    private final NatsClient natsClient;
    private final String networkId;

    ProxyConnectRequester(NatsClient natsClient, String networkId) {
        this.natsClient = natsClient;
        this.networkId = networkId;
    }

    /**
     * Asks the player's proxy to move the player, and blocks until it answers or the request times out.
     */
    ConnectOutcome requestConnect(UUID uniqueId, String registeredServerName) {
        ConnectPlayerRequest request = ConnectPlayerRequest.newBuilder()
                .setPlayerId(uniqueId.toString())
                .setServerName(registeredServerName)
                .build();
        Message answer = sendConnect(uniqueId, request);
        ConnectPlayerResponse response = parseConnectAnswer(answer);
        ConnectStatus status = toConnectStatus(response);
        return ConnectOutcome.of(status, null);
    }

    private Message sendConnect(UUID uniqueId, ConnectPlayerRequest request) {
        String subject = networkId + ".player." + uniqueId + ".connect";
        Message answer;
        try {
            answer = natsClient.request(subject, request.toByteArray(), REQUEST_TIMEOUT);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            String message = "The connect for player '" + uniqueId + "' was interrupted; "
                    + "the player may still have been moved";
            throw new CloudApiException(CloudApiException.Reason.UNKNOWN, 0, message, e);
        } catch (RuntimeException e) {
            String message = "The connect for player '" + uniqueId + "' couldn't be sent to the proxies: "
                    + e.getMessage();
            throw new CloudApiException(CloudApiException.Reason.UNAVAILABLE, 0, message, e);
        }
        if (answer == null) {
            String message = "No proxy answered the connect for player '" + uniqueId + "' within "
                    + REQUEST_TIMEOUT.toSeconds() + " seconds; the player may be offline or may still have been moved";
            throw new CloudApiException(CloudApiException.Reason.UNAVAILABLE, message);
        }
        return answer;
    }

    private static ConnectPlayerResponse parseConnectAnswer(Message answer) {
        try {
            return ConnectPlayerResponse.parseFrom(answer.getData());
        } catch (InvalidProtocolBufferException e) {
            String message = "The player's proxy sent a connect answer that can't be read";
            throw new CloudApiException(CloudApiException.Reason.UNKNOWN, 0, message, e);
        }
    }

    private static ConnectStatus toConnectStatus(ConnectPlayerResponse response) {
        return switch (response.getResult()) {
            case CONNECT_RESULT_SUCCESS -> ConnectStatus.SUCCESS;
            case CONNECT_RESULT_ALREADY_CONNECTED -> ConnectStatus.ALREADY_CONNECTED;
            case CONNECT_RESULT_SERVER_NOT_FOUND -> ConnectStatus.SERVER_NOT_REGISTERED;
            // The controller counts a result the proxy left unset as failed too.
            case CONNECT_RESULT_FAILED, CONNECT_RESULT_UNSPECIFIED -> ConnectStatus.FAILED;
            case UNRECOGNIZED -> throw new CloudApiException(
                    CloudApiException.Reason.UNKNOWN,
                    "The player's proxy sent a connect result this version doesn't know: " + response.getResultValue()
            );
        };
    }
}
